package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.School;
import java.util.UUID;

public record SchoolResponse(UUID id, String name, String taxId, String address, boolean active) {

    public static SchoolResponse from(School s) {
        return new SchoolResponse(s.getId(), s.getName(), s.getTaxId(), s.getAddress(), s.isActive());
    }
}
