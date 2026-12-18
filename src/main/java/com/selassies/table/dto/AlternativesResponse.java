package com.selassies.table.dto;

import java.time.LocalTime;
import java.util.List;

// Holds no other diner's details: only times and tables that are free.
public record AlternativesResponse(List<LocalTime> sameTable, List<FreeTableResponse> sameTime) {
}
