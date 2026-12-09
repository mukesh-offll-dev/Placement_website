package com.gces.placementcell.dto.recruitment;

/** Bulk or single moves in a job's recruitment pipeline. */
public enum RecruitmentAction {
    /** Application is being reviewed (Under Review). */
    REVIEW,
    /** Shortlisted for the selection rounds. */
    SHORTLIST,
    /** Put into a round (roundId required); the round they leave behind is marked cleared. */
    MOVE_TO_ROUND,
    /** Cleared the current round: moves to the next round, or waits for the final decision after the last. */
    CLEAR_ROUND,
    /** Final offer. */
    SELECT,
    /** Not selected; the current round is marked not cleared. */
    REJECT,
    /** Did not attend the current round; rejected with the round marked absent. */
    MARK_ABSENT,
    /** Brings a rejected application back to review. */
    REOPEN
}
