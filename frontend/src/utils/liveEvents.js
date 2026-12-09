/**
 * Live data updates. The server's session stream (/session/events) sends `event: change` with a topic
 * (applications, jobs, profile, notifications, verifications, placements) whenever something the signed-in
 * user can see is saved. useSessionGuard reads the stream and re-broadcasts each topic as a window event;
 * pages listen with useLiveRefresh and quietly reload. "all" means: reload everything (sent after a reconnect,
 * since changes made while the stream was down were missed).
 */
export const LIVE_EVENT = 'placement:live';
export const LIVE_ALL = 'all';

export function emitLive(topic) {
  if (typeof window === 'undefined' || !topic) return;
  window.dispatchEvent(new CustomEvent(LIVE_EVENT, { detail: { topic } }));
}

/** True when a live event for `topic` should trigger a reload for a listener interested in `wanted`. */
export function matchesTopic(topic, wanted) {
  return topic === LIVE_ALL || wanted.includes(topic);
}

/**
 * Incremental server-sent-events parser: feed it decoded text chunks in any split; it calls onEvent(name, data)
 * once per complete event. Comment lines (": ping") and events without a name are ignored.
 */
export function createSseParser(onEvent) {
  let buffer = '';
  let name = '';
  let data = [];
  return (chunk) => {
    buffer += chunk;
    let index;
    while ((index = buffer.search(/\r?\n/)) >= 0) {
      const line = buffer.slice(0, index);
      buffer = buffer.slice(index + (buffer[index] === '\r' ? 2 : 1));
      if (line === '') {
        if (name) onEvent(name, data.join('\n'));
        name = '';
        data = [];
      } else if (line.startsWith(':')) {
        // comment / heartbeat
      } else {
        const colon = line.indexOf(':');
        const field = colon < 0 ? line : line.slice(0, colon);
        let value = colon < 0 ? '' : line.slice(colon + 1);
        if (value.startsWith(' ')) value = value.slice(1);
        if (field === 'event') name = value;
        else if (field === 'data') data.push(value);
      }
    }
  };
}
