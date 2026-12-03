package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.Principal;
import java.time.LocalDate;
import java.util.UUID;

public record PrincipalResponse(
        UUID id,
        String name,
        String address,
        LocalDate birthDate,
        UUID schoolId,
        String schoolName) {

    public static PrincipalResponse from(Principal p) {
        return new PrincipalResponse(
                p.getId(), p.getName(), p.getAddress(), p.getBirthDate(),
                p.getSchool().getId(), p.getSchool().getName());
    }
}
