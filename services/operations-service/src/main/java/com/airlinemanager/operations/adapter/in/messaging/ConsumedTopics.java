package com.airlinemanager.operations.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it listens to. Our own copy:
 * services never import each other's classes.
 */
public final class ConsumedTopics {

    public static final String WALLET_EVENTS = "wallet.wallet.events.v1";
    public static final String WALLET_CREDITED = "wallet.WalletCredited";
    public static final String WALLET_DEBITED = "wallet.WalletDebited";
    public static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

    public static final String ROUTE_EVENTS = "network.route.events.v1";
    public static final String ROUTE_OPENED = "network.RouteOpened";
    public static final String ROUTE_CLOSED = "network.RouteClosed";

    public static final String AIRCRAFT_EVENTS = "fleet.aircraft.events.v1";
    public static final String AIRCRAFT_ASSIGNED = "fleet.AircraftAssigned";
    public static final String AIRCRAFT_UNASSIGNED = "fleet.AircraftUnassigned";

    /** Round 8 (ADR 0028): {@code ResearchCompleted} v1, study discount effects. */
    public static final String RESEARCH_EVENTS = "research.research.events.v1";
    public static final String RESEARCH_COMPLETED = "research.ResearchCompleted";
    public static final String AUDIT_DISCOUNT_PERCENT = "AUDIT_DISCOUNT_PERCENT";
    public static final String SIMULATION_DISCOUNT_PERCENT = "SIMULATION_DISCOUNT_PERCENT";
    /** Round 11 (ADR 0038): {@code ref} = {@code <SERVICE_ID>:PREMIUM|BUDGET}. */
    public static final String SERVICE_UNLOCK = "SERVICE_UNLOCK";

    /** Round 9 (brief B1): loan events for the daily loan charges. */
    public static final String LOAN_EVENTS = "banking.loan.events.v1";
    public static final String LOAN_DISBURSED = "banking.LoanDisbursed";
    public static final String LOAN_TERMS_CHANGED = "banking.LoanTermsChanged";
    public static final String LOAN_REPAID = "banking.LoanRepaid";
    public static final String LOAN_DEFAULTED = "banking.LoanDefaulted";

    /** Round 9 (brief B4): research points allocated to characteristics. */
    public static final String STANDING_EVENTS = "progression.standing.events.v1";
    public static final String CHARACTERISTIC_POINTS_ALLOCATED = "progression.CharacteristicPointsAllocated";

    /** Round 10 (brief B1): the player's daily payroll. */
    public static final String WORKFORCE_EVENTS = "staff.workforce.events.v1";
    public static final String WORKFORCE_CHANGED = "staff.WorkforceChanged";
    /** Round 12 (T-f): the staff training points, same topic. */
    public static final String TRAINING_POINTS_CHANGED = "staff.TrainingPointsChanged";

    /** Round 13 (U-d): the passenger demand penalty of the player's cargo services. */
    public static final String CARGO_SERVICES_EVENTS = "cargo.services.events.v1";
    public static final String CARGO_SERVICES_CHANGED = "cargo.CargoServicesChanged";

    public static final String WORLD_EVENTS = "world.world.events.v1";
    public static final String GAME_WORLD_STARTED = "world.GameWorldStarted";

    private ConsumedTopics() {
    }
}
