package com.nexusai.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExtractResponse(
        Person person,
        Company company,
        String rawModelOutput
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Person(
            String name,
            Integer age,
            String profession,
            String email,
            String phone,
            Address address
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Company(
            String name,
            String industry,
            String website,
            Address headquarters
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Address(
            String street,
            String city,
            String state,
            String postalCode,
            String country
    ) {}
}
