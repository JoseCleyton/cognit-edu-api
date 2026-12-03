package com.cognit.edu.service;

import com.cognit.edu.service.BnccCatalogService.Descriptor;
import dev.langchain4j.model.embedding.EmbeddingModel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Shared, public learning catalog (no student data). Recommendations always respect the descriptor's school
 * year and component; pgvector similarity is used when the extension and the embedding model are available,
 * otherwise the ranking falls back to exact descriptor match and title.
 */
@Service
public class LearningContentService {

    private static final Logger log = LoggerFactory.getLogger(LearningContentService.class);
    private static final Pattern CODE = Pattern.compile("^EF(\\d{2})[A-Z]{2}\\d{2,3}$");
    private static final String TABLE = "cognitedu_master.learning_content";

    public record Content(UUID id, String title, String type, String descriptorCode, String component,
                          int gradeYear, String url, String description) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectProvider<EmbeddingModel> embeddingModel;
    private final int dimensions;
    private final Map<String, String> queryVectors = new ConcurrentHashMap<>();
    private volatile boolean vectorReady;

    public LearningContentService(JdbcTemplate jdbc, ObjectProvider<EmbeddingModel> embeddingModel,
                                  @Value("${cognit.ai.embedding-dimensions}") int dimensions) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
        this.dimensions = dimensions;
    }

    public static Integer gradeYearOf(String descriptorCode) {
        Matcher matcher = CODE.matcher(descriptorCode == null ? "" : descriptorCode);
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : null;
    }

    public boolean vectorReady() {
        return vectorReady;
    }

    /** Creates the catalog table and, when possible, enables pgvector. Safe to run repeatedly. */
    public void prepare() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS %s (
                    id uuid PRIMARY KEY,
                    title varchar(200) NOT NULL,
                    type varchar(20) NOT NULL CHECK (type IN ('VIDEO','LEITURA','DESAFIO')),
                    descriptor_code varchar(20) NOT NULL,
                    component varchar(100) NOT NULL,
                    grade_year smallint NOT NULL,
                    url varchar(500) NOT NULL,
                    description varchar(1000),
                    UNIQUE (descriptor_code, url)
                )""".formatted(TABLE));
        try {
            jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");
            jdbc.execute("ALTER TABLE %s ADD COLUMN IF NOT EXISTS embedding vector(%d)".formatted(TABLE, dimensions));
            jdbc.execute("""
                    CREATE INDEX IF NOT EXISTS idx_learning_content_embedding
                    ON %s USING hnsw (embedding vector_cosine_ops)""".formatted(TABLE));
            vectorReady = true;
            log.info("pgvector enabled for learning content recommendations ({} dimensions).", dimensions);
        } catch (DataAccessException exception) {
            vectorReady = false;
            log.warn("pgvector unavailable; recommendations use descriptor/year/component matching only: {}",
                    exception.getMostSpecificCause().getMessage());
        }
    }

    public List<Content> list() {
        return jdbc.query("""
                SELECT id, title, type, descriptor_code, component, grade_year, url, description
                FROM %s ORDER BY descriptor_code, title""".formatted(TABLE), (rs, i) -> content(rs));
    }

    public Content create(String title, String type, String descriptorCode, String component, String url,
                          String description) {
        Integer year = gradeYearOf(descriptorCode);
        if (year == null) {
            throw new IllegalArgumentException("Descriptor must be a BNCC code of the Ensino Fundamental");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO %s (id, title, type, descriptor_code, component, grade_year, url, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""".formatted(TABLE),
                id, title, type, descriptorCode, component, year, url, description);
        embedMissing();
        return jdbc.queryForObject("""
                SELECT id, title, type, descriptor_code, component, grade_year, url, description
                FROM %s WHERE id = ?""".formatted(TABLE), (rs, i) -> content(rs), id);
    }

    public boolean delete(UUID id) {
        return jdbc.update("DELETE FROM %s WHERE id = ?".formatted(TABLE), id) > 0;
    }

    public void seed(List<String[]> rows) {
        for (String[] r : rows) {
            Integer year = gradeYearOf(r[0]);
            if (year == null) {
                continue;
            }
            jdbc.update("""
                    INSERT INTO %s (id, title, type, descriptor_code, component, grade_year, url, description)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (descriptor_code, url) DO NOTHING"""
                    .formatted(TABLE), UUID.randomUUID(), r[1], r[2], r[0], r[3], year, r[4], r[5]);
        }
    }

    /** Generates embeddings for catalog items that do not have one yet (public data only). */
    public void embedMissing() {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (!vectorReady || model == null) {
            return;
        }
        try {
            List<Content> pending = jdbc.query("""
                    SELECT id, title, type, descriptor_code, component, grade_year, url, description
                    FROM %s WHERE embedding IS NULL""".formatted(TABLE), (rs, i) -> content(rs));
            for (Content item : pending) {
                String text = item.title() + ". " + (item.description() == null ? "" : item.description());
                String vector = toVector(model.embed(text).content().vector());
                jdbc.update("UPDATE %s SET embedding = ?::vector WHERE id = ?".formatted(TABLE), vector, item.id());
            }
        } catch (RuntimeException exception) {
            log.warn("Could not generate content embeddings: {}", exception.toString());
        }
    }

    /** Best contents for a weak descriptor, restricted to the descriptor's year and component. */
    public List<Content> recommend(Descriptor descriptor, int limit) {
        Integer year = gradeYearOf(descriptor.code());
        if (year == null) {
            return List.of();
        }
        String vector = vectorReady ? queryVector(descriptor) : null;
        String order = vector == null
                ? "(descriptor_code = ?) DESC, title"
                : "(descriptor_code = ?) DESC, embedding <=> ?::vector NULLS LAST, title";
        Object[] args = vector == null
                ? new Object[] {descriptor.component(), year, descriptor.code(), limit}
                : new Object[] {descriptor.component(), year, descriptor.code(), vector, limit};
        try {
            return jdbc.query("""
                    SELECT id, title, type, descriptor_code, component, grade_year, url, description
                    FROM %s WHERE component = ? AND grade_year = ?
                    ORDER BY %s LIMIT ?""".formatted(TABLE, order), (rs, i) -> content(rs), args);
        } catch (DataAccessException exception) {
            log.warn("Content recommendation failed: {}", exception.getMostSpecificCause().getMessage());
            return List.of();
        }
    }

    private String queryVector(Descriptor descriptor) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if (model == null) {
            return null;
        }
        String cached = queryVectors.get(descriptor.code());
        if (cached != null) {
            return cached;
        }
        try {
            String vector = toVector(model.embed(descriptor.description()).content().vector());
            queryVectors.put(descriptor.code(), vector);
            return vector;
        } catch (RuntimeException exception) {
            log.warn("Could not embed descriptor {}: {}", descriptor.code(), exception.toString());
            return null;
        }
    }

    private static String toVector(float[] values) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.length; i++) {
            sb.append(i == 0 ? "" : ",").append(values[i]);
        }
        return sb.append(']').toString();
    }

    private static Content content(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Content(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("type"),
                rs.getString("descriptor_code"), rs.getString("component"), rs.getInt("grade_year"),
                rs.getString("url"), rs.getString("description"));
    }
}
