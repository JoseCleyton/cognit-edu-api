package com.cognit.edu.master;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.query.parser.PartTree;

class MasterLicenseRepositoryTest {

    @Test
    void parsesStableLicenseOrder() {
        PartTree query = new PartTree("findAllByOrderByCreatedAtDescIdAsc", MasterLicense.class);
        assertEquals(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")), query.getSort());
    }
}
