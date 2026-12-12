package com.airlinemanager.research.application.port.out;

import com.airlinemanager.research.domain.model.ResearchTree;

/** The research tree, from the reference data seeded in V1 ({@code research_item}). Plain reads. */
public interface ResearchCatalogue {

    ResearchTree tree();
}
