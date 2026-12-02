package io.skillverge.gateway.dto;

import jakarta.validation.constraints.NotBlank;

public record SimulateClientRequest(
    @NotBlank String clientProfile
) {}
