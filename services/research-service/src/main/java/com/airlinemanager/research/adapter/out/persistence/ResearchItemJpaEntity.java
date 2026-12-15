package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.util.ArrayList;
import java.util.List;

/** JPA mapping of a {@code research_item} row (reference data seeded in V1, read-only). */
@Entity
@Immutable
@Table(name = "research_item")
class ResearchItemJpaEntity {

    @Id
    @Column(name = "research_id")
    private String researchId;

    @Column(name = "track", nullable = false)
    private String track;

    @Column(name = "level", nullable = false)
    private short level;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "cost", nullable = false)
    private long cost;

    @Column(name = "duration_seconds", nullable = false)
    private int durationSeconds;

    @Column(name = "general_level")
    private Short generalLevel;

    @Column(name = "general_count")
    private Short generalCount;

    @Column(name = "effect_kind", nullable = false)
    private String effectKind;

    @Column(name = "effect_ref")
    private String effectRef;

    @Column(name = "second_effect_ref")
    private String secondEffectRef;

    @Column(name = "effect_value")
    private Long effectValue;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @ElementCollection
    @CollectionTable(name = "research_prerequisite", joinColumns = @JoinColumn(name = "research_id"))
    @Column(name = "prerequisite_id")
    private List<String> prerequisites = new ArrayList<>();

    protected ResearchItemJpaEntity() {
    }

    String getResearchId() { return researchId; }
    String getTrack() { return track; }
    short getLevel() { return level; }
    String getKind() { return kind; }
    String getName() { return name; }
    long getCost() { return cost; }
    int getDurationSeconds() { return durationSeconds; }
    Short getGeneralLevel() { return generalLevel; }
    Short getGeneralCount() { return generalCount; }
    String getEffectKind() { return effectKind; }
    String getEffectRef() { return effectRef; }
    String getSecondEffectRef() { return secondEffectRef; }
    Long getEffectValue() { return effectValue; }
    int getSortOrder() { return sortOrder; }
    List<String> getPrerequisites() { return prerequisites; }
}
