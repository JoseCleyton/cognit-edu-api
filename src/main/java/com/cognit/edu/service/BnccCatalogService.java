package com.cognit.edu.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Read-only access to the BNCC catalog shared by every tenant (no student data lives here). */
@Service
public class BnccCatalogService {

    private static final Logger log = LoggerFactory.getLogger(BnccCatalogService.class);
    private static final int MAX_RESULTS = 50;

    public record Descriptor(String code, String component, String description) {
    }

    private final JdbcTemplate jdbcTemplate;

    public BnccCatalogService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Descriptor> search(String query, String component) {
        String like = "%" + (query == null ? "" : escapeLike(query.trim().toLowerCase())) + "%";
        try {
            return jdbcTemplate.query("""
                    SELECT code, component, description FROM cognitedu_master.bncc_descriptor
                    WHERE (lower(code) LIKE ? ESCAPE '\\' OR lower(description) LIKE ? ESCAPE '\\')
                      AND (?::text IS NULL OR component = ?)
                    ORDER BY code LIMIT %d""".formatted(MAX_RESULTS),
                    (rs, row) -> new Descriptor(rs.getString(1), rs.getString(2), rs.getString(3)),
                    like, like, blankToNull(component), blankToNull(component));
        } catch (DataAccessException exception) {
            log.warn("BNCC catalog unavailable: {}", exception.getMessage());
            return List.of();
        }
    }

    public Map<String, Descriptor> describe(Collection<String> codes) {
        Map<String, Descriptor> result = new HashMap<>();
        if (codes.isEmpty()) {
            return result;
        }
        try {
            String placeholders = String.join(",", codes.stream().map(code -> "?").toList());
            jdbcTemplate.query(
                    "SELECT code, component, description FROM cognitedu_master.bncc_descriptor WHERE code IN ("
                            + placeholders + ")",
                    rs -> {
                        result.put(rs.getString(1),
                                new Descriptor(rs.getString(1), rs.getString(2), rs.getString(3)));
                    },
                    codes.toArray());
        } catch (DataAccessException exception) {
            log.warn("BNCC catalog unavailable: {}", exception.getMessage());
        }
        return result;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
