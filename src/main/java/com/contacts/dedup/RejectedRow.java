package com.contacts.dedup;

/** A row that could not be loaded, kept with its reason so it is never silently dropped. */
public record RejectedRow(int line, String reason, String raw) {}
