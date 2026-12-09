package com.gces.placementcell.entity.enums;

/** Where a placement record came from. */
public enum PlacementRecordSource {
    /** Selected in a campus drive through the portal (linked to the application). */
    CAMPUS,
    /** Added by the placement cell (off-campus offer, pool drive, earlier years). */
    MANUAL,
    /** Created from a student marked placed before placement records existed. */
    LEGACY
}
