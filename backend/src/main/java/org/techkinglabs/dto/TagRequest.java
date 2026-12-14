package org.techkinglabs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TagRequest(
    @NotBlank(message = "Tag name is required")
    @Size(max = 50, message = "Tag name is too long") String name,
    @NotBlank(message = "Colour is required")
    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Colour must be a hex value like #22c55e")
    String color
) {}
