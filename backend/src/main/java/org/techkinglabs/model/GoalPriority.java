package org.techkinglabs.model;

/**
 * Verbal goal priority (not a numeric scale). {@code MEDIUM} is the
 * default: goals created before priority existed, and create requests
 * that omit it, are medium. On update an absent/null priority leaves
 * the stored value unchanged, so a client that does not know about
 * priority cannot reset it.
 */
public enum GoalPriority {
    HIGH,
    MEDIUM,
    LOW
}
