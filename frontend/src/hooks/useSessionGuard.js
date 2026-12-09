import { useEffect } from 'react';
import { API_BASE_URL, getCurrentUser, getToken } from '../services/authService.js';
import { createSseParser, emitLive, LIVE_ALL } from '../utils/liveEvents.js';

const FALLBACK_MS = 30000;
const RECONNECT_MS = 5000;
// The push is sent as soon as the change is saved, which can be before the browser has received the
// reply to its own request. When the user changed their own email or password, that reply carries the
// new token: checking at once would use the old one, get a 401 and sign them out. Wait briefly first.
const RECHECK_DELAY_MS = 1500;

/**
 * Signs the browser out the moment the signed-in account is deactivated, deleted or changed elsewhere.
 *
 * The server pushes a "recheck" message over a server-sent-event stream (/session/events) when such a
 * change is saved; the browser then asks /auth/me, and a 401 is handled by the shared axios client, which
 * clears the session and returns to the sign-in page. If the stream is unavailable, a slower poll (and a
 * check whenever the tab is focused) does the same job. The same stream carries "change" events that keep
 * pages live (see utils/liveEvents.js). Errors are ignored on purpose: a network blip
 * must not sign anyone out.
 */
export default function useSessionGuard() {
  useEffect(() => {
    let stopped = false;
    let controller = null;
    let retry = null;
    let pending = null;
    let connectedBefore = false;

    const recheckSoon = () => {
      clearTimeout(pending);
      pending = setTimeout(() => {
        if (!stopped) Promise.resolve(getCurrentUser()).catch(() => {});
      }, RECHECK_DELAY_MS);
    };

    const check = () => {
      if (document.hidden) return;
      Promise.resolve(getCurrentUser()).catch(() => {});
    };

    const connect = async () => {
      const token = getToken();
      if (stopped || !token || typeof fetch !== 'function' || typeof TextDecoder === 'undefined') return;
      controller = new AbortController();
      try {
        const response = await fetch(`${API_BASE_URL}/session/events`, {
          headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
          signal: controller.signal,
        });
        if (response.status === 401) {
          // The session is already dead: let the shared client sign out and redirect.
          Promise.resolve(getCurrentUser()).catch(() => {});
          return;
        }
        if (!response.ok || !response.body) throw new Error('stream unavailable');
        // After a reconnect, anything saved while the stream was down was missed: reload everything.
        if (connectedBefore) emitLive(LIVE_ALL);
        connectedBefore = true;
        const reader = response.body.getReader();
        const decoder = new TextDecoder();
        const feed = createSseParser((name, data) => {
          if (name === 'recheck') recheckSoon();
          else if (name === 'change') emitLive(data.trim());
        });
        for (;;) {
          const { done, value } = await reader.read();
          if (done) break;
          feed(decoder.decode(value, { stream: true }));
        }
      } catch {
        // fall through to reconnect
      }
      if (!stopped) retry = setTimeout(connect, RECONNECT_MS);
    };

    connect();
    const timer = setInterval(check, FALLBACK_MS);
    window.addEventListener('focus', check);
    document.addEventListener('visibilitychange', check);
    return () => {
      stopped = true;
      clearInterval(timer);
      clearTimeout(retry);
      clearTimeout(pending);
      controller?.abort();
      window.removeEventListener('focus', check);
      document.removeEventListener('visibilitychange', check);
    };
  }, []);
}
