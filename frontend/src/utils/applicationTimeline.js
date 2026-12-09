/** Helpers for the student application timeline. */

export const stageIndexForLabel = (label) => {
  const text = String(label || '').toLowerCase();
  if (text.includes('appl')) return 0;
  if (text.includes('review')) return 1;
  if (text.includes('shortlist')) return 2;
  if (text.includes('interview') || text.includes('round')) return 3;
  if (text.includes('decision') || text.includes('select') || text.includes('reject')) return 4;
  return -1;
};

/**
 * Every event that belongs to one stage, oldest first. Selection rounds all land on the Interview
 * stage, so each round keeps its own row. A "Not cleared Round N" entry is folded into the round it
 * refers to rather than shown twice.
 */
export const eventsForStage = (timeline, stageIndex) => {
  const events = timeline.filter((event) => stageIndexForLabel(event.stageLabel) === stageIndex);
  const byLabel = new Map(events.map((event) => [String(event.stageLabel || '').trim().toLowerCase(), event]));
  const merged = new Map();
  const kept = [];
  events.forEach((event) => {
    const match = /^not cleared\s+(.+)$/i.exec(String(event.stageLabel || '').trim());
    const target = match && byLabel.get(match[1].trim().toLowerCase());
    if (target && target !== event) {
      const notes = merged.get(target) || [];
      if (event.remarks) notes.push(event.remarks);
      merged.set(target, notes);
    } else {
      kept.push(event);
    }
  });
  return kept.map((event) => {
    const extra = merged.get(event);
    if (!extra) return event;
    return { ...event, status: 'FAILED', remarks: [event.remarks, ...extra].filter(Boolean).join('\n') };
  });
};
