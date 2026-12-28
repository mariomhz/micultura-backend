package com.micultura.backend.importer;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/** An official publisher of events. */
public interface EventSource {

    /** Shown to users as attribution and stored in Evento.fuente. */
    String name();

    Result fetch() throws IOException;

    /**
     * @param events    events that were read correctly
     * @param listedIds every id the source currently lists, including any that
     *                  could not be read, so a parsing problem is not mistaken
     *                  for a cancelled event
     */
    record Result(List<ImportedEvent> events, Set<String> listedIds) {}
}
