package com.cognit.edu.config;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Creates the shared BNCC catalog and loads a starter set. The catalog is reference data and must be
 * completed with an official import; the exam module accepts any well-formed BNCC code.
 */
@Component
@Order(2)
public class BnccCatalogInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(BnccCatalogInitializer.class);

    private static final List<String[]> STARTER = List.of(
            new String[] {"EF06MA01", "Matemática",
                    "Comparar, ordenar, ler e escrever números naturais e números racionais cuja representação decimal é finita, fazendo uso da reta numérica."},
            new String[] {"EF06MA07", "Matemática",
                    "Compreender, comparar e ordenar frações associadas às ideias de partes de inteiros, resultado da divisão, razão e operador."},
            new String[] {"EF06MA08", "Matemática",
                    "Reconhecer que os números racionais positivos podem ser expressos nas formas fracionária e decimal e relacioná-los a pontos na reta numérica."},
            new String[] {"EF06MA11", "Matemática",
                    "Resolver e elaborar problemas com números racionais positivos na representação decimal, envolvendo as quatro operações fundamentais e a potenciação."});

    private final JdbcTemplate jdbcTemplate;

    public BnccCatalogInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        try {
            jdbcTemplate.execute("""
                    CREATE TABLE IF NOT EXISTS cognitedu_master.bncc_descriptor (
                        code varchar(20) PRIMARY KEY,
                        component varchar(100) NOT NULL,
                        description varchar(1000) NOT NULL
                    )""");
            for (String[] row : STARTER) {
                jdbcTemplate.update("""
                        INSERT INTO cognitedu_master.bncc_descriptor (code, component, description)
                        VALUES (?, ?, ?) ON CONFLICT (code) DO NOTHING""", row[0], row[1], row[2]);
            }
        } catch (DataAccessException exception) {
            log.warn("Could not prepare the BNCC catalog (insufficient privileges?): {}", exception.getMessage());
        }
    }
}
