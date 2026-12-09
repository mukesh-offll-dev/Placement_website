import { useEffect, useRef } from 'react';
import { LIVE_EVENT, matchesTopic } from '../utils/liveEvents.js';

const DEBOUNCE_MS = 300;

/**
 * Calls `reload` when the server says data under one of `topics` changed (see utils/liveEvents.js).
 * Bursts are debounced; reloads while the tab is hidden wait until it is visible again. `reload` should
 * refresh quietly (no full-page spinner) so the page does not flicker.
 */
export default function useLiveRefresh(topics, reload) {
  const reloadRef = useRef(reload);
  useEffect(() => {
    reloadRef.current = reload;
  });
  const key = (Array.isArray(topics) ? topics : [topics]).join(',');

  useEffect(() => {
    const wanted = key.split(',');
    let timer = null;
    let missed = false;
    const run = () => {
      if (document.hidden) {
        missed = true;
        return;
      }
      Promise.resolve()
        .then(() => reloadRef.current?.())
        .catch(() => {});
    };
    const onLive = (event) => {
      if (!matchesTopic(event.detail?.topic, wanted)) return;
      clearTimeout(timer);
      timer = setTimeout(run, DEBOUNCE_MS);
    };
    const onVisible = () => {
      if (!document.hidden && missed) {
        missed = false;
        run();
      }
    };
    window.addEventListener(LIVE_EVENT, onLive);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      clearTimeout(timer);
      window.removeEventListener(LIVE_EVENT, onLive);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [key]);
}
