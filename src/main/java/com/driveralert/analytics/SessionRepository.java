package com.driveralert.analytics;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

public interface SessionRepository {
    record History(List<SessionRecord> sessions, int unreadableFiles) {
        public History {
            sessions = List.copyOf(sessions);
        }
    }

    History load() throws IOException;
    void save(SessionRecord session) throws IOException;
    void delete(UUID id) throws IOException;
    int clear() throws IOException;
}
