package com.ibs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class IncidentStore {
    private static final Logger log = LoggerFactory.getLogger(IncidentStore.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> TICKET = new TypeReference<>() {};
    private final Map<String, Map<String, Object>> memory = new LinkedHashMap<>();
    private long sequence = 1000;
    private final String url = System.getenv("ITSM_INCIDENT_JDBC_URL");

    IncidentStore() {
        if (url != null && !url.isBlank()) {
            transact(tx -> {
                try (var statement = tx.connection.prepareStatement(
                        "SELECT 1 FROM uniq_itsm.incident LIMIT 1")) {
                    statement.executeQuery().close();
                }
                return null;
            });
            log.info("Supabase incident storage is ready");
        }
    }

    @FunctionalInterface
    interface Work<T> { T run(Transaction transaction) throws SQLException; }

    <T> T transact(Work<T> work) {
        if (url == null || url.isBlank()) {
            try {
                return work.run(new Transaction(null));
            } catch (SQLException error) {
                throw unavailable(error);
            }
        }
        try (Connection connection = DriverManager.getConnection(url,
                System.getenv("ITSM_INCIDENT_DB_USER"), System.getenv("ITSM_INCIDENT_DB_PASSWORD"))) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(new Transaction(connection));
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException error) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                throw error;
            }
        } catch (SQLException error) {
            throw unavailable(error);
        }
    }

    private ResponseStatusException unavailable(SQLException error) {
        Throwable cause = error;
        while (cause.getCause() != null) cause = cause.getCause();
        log.warn("Incident storage SQL state: {}; connection error type: {}",
                error.getSQLState(), cause.getClass().getSimpleName());
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Incident storage unavailable");
    }

    final class Transaction {
        private final Connection connection;

        private Transaction(Connection connection) {
            this.connection = connection;
        }

        List<Map<String, Object>> list() throws SQLException {
            if (connection == null) return new ArrayList<>(memory.values());
            try (var statement = connection.prepareStatement("SELECT payload FROM uniq_itsm.incident ORDER BY number");
                 var results = statement.executeQuery()) {
                List<Map<String, Object>> tickets = new ArrayList<>();
                while (results.next()) tickets.add(decode(results.getString(1)));
                return tickets;
            }
        }

        void lockCreation() throws SQLException {
            if (connection == null) return;
            try (var statement = connection.prepareStatement("SELECT pg_advisory_xact_lock(31580326, 1)")) {
                statement.execute();
            }
        }

        long nextNumber() throws SQLException {
            if (connection == null) return ++sequence;
            try (var statement = connection.prepareStatement(
                    "SELECT count(*), CASE WHEN count(*) < 500 THEN nextval('uniq_itsm.incident_number') END FROM uniq_itsm.incident");
                 var result = statement.executeQuery()) {
                result.next();
                if (result.getLong(1) >= 500) throw capacity();
                return result.getLong(2);
            }
        }

        Map<String, Object> findAutosys(String requestId) throws SQLException {
            if (connection == null) return memory.values().stream().filter(t -> requestId.equals(t.get("requestId"))).findFirst().orElse(null);
            return find("SELECT payload FROM uniq_itsm.incident WHERE autosys_request_id = ?", requestId);
        }

        Map<String, Object> findForUpdate(String id) throws SQLException {
            if (connection == null) return memory.get(id);
            if (!id.matches("INC[0-9]{7,18}")) return null;
            return find("SELECT payload FROM uniq_itsm.incident WHERE number = ? FOR UPDATE", Long.parseLong(id.substring(3)));
        }

        private Map<String, Object> find(String query, Object key) throws SQLException {
            try (var statement = connection.prepareStatement(query)) {
                statement.setObject(1, key);
                try (var result = statement.executeQuery()) {
                    return result.next() ? decode(result.getString(1)) : null;
                }
            }
        }

        void insert(long number, String autosysRequestId, Map<String, Object> ticket) throws SQLException {
            if (connection == null) {
                if (memory.size() >= 500) throw capacity();
                memory.put(ticket.get("id").toString(), ticket);
                return;
            }
            try (var statement = connection.prepareStatement(
                    "INSERT INTO uniq_itsm.incident(number, autosys_request_id, payload) VALUES (?, ?, CAST(? AS jsonb))")) {
                statement.setLong(1, number);
                statement.setString(2, autosysRequestId);
                statement.setString(3, encode(ticket));
                statement.executeUpdate();
            }
        }

        void save(String id, Map<String, Object> ticket) throws SQLException {
            if (connection == null) return;
            try (var statement = connection.prepareStatement("UPDATE uniq_itsm.incident SET payload = CAST(? AS jsonb) WHERE number = ?")) {
                statement.setString(1, encode(ticket));
                statement.setLong(2, Long.parseLong(id.substring(3)));
                statement.executeUpdate();
            }
        }
    }

    private static ResponseStatusException capacity() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Training capacity reached");
    }

    private static Map<String, Object> decode(String value) throws SQLException {
        try {
            return JSON.readValue(value, TICKET);
        } catch (JsonProcessingException error) {
            throw new SQLException("Invalid stored incident", error);
        }
    }

    private static String encode(Map<String, Object> ticket) throws SQLException {
        try {
            return JSON.writeValueAsString(ticket);
        } catch (JsonProcessingException error) {
            throw new SQLException("Could not serialize incident", error);
        }
    }
}
