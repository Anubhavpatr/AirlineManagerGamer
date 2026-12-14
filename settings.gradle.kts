rootProject.name = "airline-manager"

include("libs:domain-core")
include("libs:outbox")
include("libs:job-lease")
include("libs:contract-testing")

include("services:gateway-service")
include("services:auth-service")
include("services:player-service")
include("services:wallet-service")
include("services:home-view-service")
include("services:world-service")
include("services:network-service")
include("services:fleet-service")
include("services:operations-service")
include("services:research-service")
include("services:banking-service")
include("services:progression-service")
