package com.gces.placementcell.dto.recruitment;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record RoundOrderRequest(@NotNull List<Long> roundIds) {
}
