package com.betterrtp.ui;

import com.betterrtp.core.Destination;

import java.util.List;

/** Contents of a list screen; {@code query} is empty unless the entries came from a search. */
record Listing(String query, List<Destination> entries) {
}
