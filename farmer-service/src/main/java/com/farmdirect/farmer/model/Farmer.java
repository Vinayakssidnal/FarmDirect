package com.farmdirect.farmer.model;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "farmers")
@Getter
@Setter
@NoArgsConstructor
public class Farmer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true, length = 10)
    private String phone;

    private String village;

    @Column(nullable = false)
    private String district;

    /** e.g. ORGANIC, NATURAL, CONVENTIONAL */
    private String farmType;

    @Column(length = 320)
    private String ownerEmail;

    @Column(unique = true, length = 64)
    private String seedKey;

    private boolean verified;

    private boolean active = true;

    private double rating;

    private int ratingCount;

    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
