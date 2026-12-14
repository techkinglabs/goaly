package org.techkinglabs.dto;

import java.time.LocalDate;

/** A goal's earliest entry date, from the grouped first-entry query. */
public record GoalFirstEntryView(
        Long goalId,
        LocalDate firstEntryDate
) {}
