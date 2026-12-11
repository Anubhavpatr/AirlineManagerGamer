# Decisions log: Agent 4 (integrator, phase 5b merge and phase 6 research)

The project owner pre-approved every option marked "(Recommended)". Each decision lists the
question, what was chosen, and why.

## Research (fleet brief)

| # | Question | Chosen | Why |
|---|---|---|---|
| R1 | Who owns aircraft models? | Fleet, as read-only reference data seeded by migration (Recommended) | Only Fleet uses them. This mirrors World's airports. |
| R2 | How a runway maps to an aircraft category | World derives `RunwayCategory` 1..10 from `runwayMeters` (300 m steps from 1,000 m). No migration. Additive `runwayCategory` on `AirportResponse`. (Recommended) | The airport is World's data and the category is a pure function of it. Nothing stored means nothing to migrate. |
| R3 | How Fleet learns route distance and category | Local `route_replica` built from `network.route.events.v1`, with categories through the world ACL. No change to network events. (Recommended) | Network stays untouched, so the three fleet agents do not conflict with each other. |
| R4 | Wear accrual | Derived from game time and the rotation count. No ticking job. (Recommended) | Same approach as the Home game clock. No scheduler, no event storm. |
| R5 | Home contract | Additive `fleet` object, amending section 6 through ADR 0011 (Recommended) | The Fleet button needs a count. The field is additive, so v1 stays. |
| R6 | ADR number for fleet | 0011 | 0008–0010 were taken by the 5b agents. |
| R7 | Sources | Both sources were fetched and summarised in our own words. Unread pages are listed in the brief. | As the task required. |

## Integration

(filled in during the merge)
