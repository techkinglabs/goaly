package org.techkinglabs.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * A label a goal can carry; a goal may have several tags at once
 * (many-to-many via {@link GoalTag}). Names are unique
 * case-insensitively, enforced in the service and by a unique index
 * on lower(name).
 */
@Entity
@Table(name = "tags")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Tag {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    @NotBlank(message = "Tag name is required")
    @Size(max = 50, message = "Tag name is too long")
    private String name;

    /** Hex colour like #22c55e, chosen from a preset palette in the UI. */
    @Column(nullable = false, length = 7)
    @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Colour must be a hex value like #22c55e")
    private String color;
}
