package com.cognit.edu.config;

import com.cognit.edu.service.LearningContentService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** Prepares the shared learning catalog and loads a curated starter set (Khan Academy Brasil, 6º ano). */
@Component
@Order(4)
public class LearningCatalogInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(LearningCatalogInitializer.class);
    private static final String KHAN = "https://pt.khanacademy.org/math/6-ano-matematica";
    private static final String MATH = "Matemática";

    // descriptor, title, type, component, url, description
    private static final List<String[]> STARTER = List.of(
            new String[] {"EF06MA01", "Khan Academy: sistema de numeração decimal (6º ano)", "VIDEO", MATH,
                    KHAN + "/numeros-sistema-de-numeracao-decimal-6ano",
                    "Leitura, escrita, comparação e ordenação de números naturais e decimais na reta numérica."},
            new String[] {"EF06MA01", "Khan Academy: operações com números naturais (6º ano)", "DESAFIO", MATH,
                    KHAN + "/numeros-operacoes-com-numeros-naturais-6ano",
                    "Exercícios com as quatro operações e potência de números naturais."},
            new String[] {"EF06MA07", "Khan Academy: frações (6º ano)", "VIDEO", MATH, KHAN + "/numeros-fracoes",
                    "Videoaulas e exercícios sobre frações como partes do inteiro, divisão, razão e operador."},
            new String[] {"EF06MA07", "Khan Academy: frações equivalentes", "DESAFIO", MATH,
                    KHAN + "/numeros-fracoes/fracoes-equivalentes",
                    "Prática de frações equivalentes, comparação e ordenação de frações."},
            new String[] {"EF06MA08", "Khan Academy: sistema de numeração decimal (6º ano)", "VIDEO", MATH,
                    KHAN + "/numeros-sistema-de-numeracao-decimal-6ano",
                    "Relação entre as formas fracionária e decimal e posição na reta numérica."},
            new String[] {"EF06MA08", "Khan Academy: frações (6º ano)", "LEITURA", MATH, KHAN + "/numeros-fracoes",
                    "Representação fracionária de números racionais e conversão para decimal."},
            new String[] {"EF06MA11", "Khan Academy: operações com números naturais (6º ano)", "VIDEO", MATH,
                    KHAN + "/numeros-operacoes-com-numeros-naturais-6ano",
                    "Problemas de várias etapas com as quatro operações e potenciação."},
            new String[] {"EF06MA11", "Khan Academy: matemática EF 6º ano (curso completo)", "DESAFIO", MATH, KHAN,
                    "Curso completo do 6º ano para praticar problemas com números racionais decimais."});

    private final LearningContentService service;

    public LearningCatalogInitializer(LearningContentService service) {
        this.service = service;
    }

    @Override
    public void run(String... args) {
        try {
            service.prepare();
            service.seed(STARTER);
            service.embedMissing();
        } catch (DataAccessException exception) {
            log.warn("Could not prepare the learning catalog (insufficient privileges?): {}", exception.getMessage());
        }
    }
}
