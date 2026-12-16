package com.dh.duckstore.shared.error;

/** One invalid input field and why it is invalid. */
public record FieldErrorItem(String field, String message) {
}
