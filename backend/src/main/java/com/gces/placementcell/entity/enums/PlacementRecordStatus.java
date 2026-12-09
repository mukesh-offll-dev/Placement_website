package com.gces.placementcell.entity.enums;

/** A placement record is never deleted: a withdrawn or cancelled offer is REVOKED and can be restored. */
public enum PlacementRecordStatus {
    CONFIRMED,
    REVOKED
}
