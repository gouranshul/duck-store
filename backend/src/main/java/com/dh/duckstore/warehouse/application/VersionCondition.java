package com.dh.duckstore.warehouse.application;

/**
 * The precondition of an edit, taken from the If-Match header: either a specific version,
 * or "*" (any current version).
 */
public sealed interface VersionCondition {

    record Exactly(long version) implements VersionCondition {
    }

    record Any() implements VersionCondition {
    }
}
