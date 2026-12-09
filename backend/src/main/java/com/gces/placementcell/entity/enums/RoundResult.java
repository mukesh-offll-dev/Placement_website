package com.gces.placementcell.entity.enums;

/** How a candidate did in one recruitment round of a job. */
public enum RoundResult {
    /** In the round; no outcome yet. */
    PENDING,
    /** Cleared the round. */
    CLEARED,
    /** Did not clear the round (the application is rejected at the same time). */
    NOT_CLEARED,
    /** Did not attend the round. */
    ABSENT
}
