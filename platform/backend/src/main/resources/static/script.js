
const API_URL = "http://localhost:8080/api/recovery-events";
const HEALTH_URL = "http://localhost:8080/api/application-status";
const SIMULATION_URL = "http://localhost:8080/api/simulate-failure";

let dashboardLoading = false;
let simulationRunning = false;

// Display dashboard messages.
function showAlert(message, type) {
    const alertBox = document.getElementById("connectionAlert");

    if (!alertBox) return;

    alertBox.className = "alert alert-" + type;
    alertBox.textContent = message;
}

// Convert event timestamps safely.
function getEventTime(event) {
    const timestamp = new Date(event.eventTime).getTime();

    return Number.isFinite(timestamp) ? timestamp : null;
}

// Sort events chronologically.
function sortEvents(events) {
    return [...events].sort((a, b) => {
        const timeA = getEventTime(a);
        const timeB = getEventTime(b);

        if (timeA === null && timeB === null) {
            return Number(a.id) - Number(b.id);
        }

        if (timeA === null) return 1;
        if (timeB === null) return -1;

        return timeA - timeB || Number(a.id) - Number(b.id);
    });
}

// Calculate failure and recovery statistics.
function calculateRecoveryStats(events) {

    const sortedEvents = sortEvents(events);

    const failures = sortedEvents.filter(
        event => event.eventType === "FAILURE"
    );

    const recoveries = sortedEvents.filter(
        event => event.eventType === "RECOVERY"
    );

    // Keep unmatched failures separately for each container.
    const pendingFailures = new Map();

    const recoveryPairs = [];

    for (const event of sortedEvents) {

        const container = event.containerName || "unknown";

        if (!pendingFailures.has(container)) {
            pendingFailures.set(container, []);
        }

        const containerFailures = pendingFailures.get(container);

        if (event.eventType === "FAILURE") {

            const failureTime = getEventTime(event);

            if (failureTime !== null) {
                containerFailures.push(event);
            }

        } else if (event.eventType === "RECOVERY") {

            const recoveryTime = getEventTime(event);

            if (recoveryTime === null) continue;

            if (containerFailures.length > 0) {

                // Match recovery with the latest preceding failure.
                const failure = containerFailures.pop();

                const failureTime = getEventTime(failure);

                const durationSeconds =
                    (recoveryTime - failureTime) / 1000;

                if (
                    Number.isFinite(durationSeconds) &&
                    durationSeconds >= 0
                ) {
                    recoveryPairs.push({
                        failure,
                        recovery: event,
                        durationSeconds,
                        recoveryTime
                    });
                }

                // Clear older repeated failures from the same incident.
                // They must not be paired with a future recovery.
                containerFailures.length = 0;
            }
        }
    }

    // Calculate average from valid recovery pairs.
    const totalRecoverySeconds = recoveryPairs.reduce(
        (total, pair) => total + pair.durationSeconds,
        0
    );

    const averageSeconds = recoveryPairs.length > 0
        ? totalRecoverySeconds / recoveryPairs.length
        : null;

    // Find the most recent successful recovery pair.
    recoveryPairs.sort(
        (a, b) => a.recoveryTime - b.recoveryTime
    );

    const latestPair = recoveryPairs.length > 0
        ? recoveryPairs[recoveryPairs.length - 1]
        : null;

    const lastRecoverySeconds = latestPair
        ? latestPair.durationSeconds
        : null;

    // Recovery success rate based on recorded event counts.
    const successRate = failures.length > 0
        ? (recoveries.length / failures.length) * 100
        : null;

    return {
        failureCount: failures.length,
        recoveryCount: recoveries.length,
        averageSeconds,
        lastRecoverySeconds,
        successRate,
        matchedRecoveryCount: recoveryPairs.length
    };
}

// Format seconds into readable duration.
function formatDuration(seconds) {

    if (seconds === null || !Number.isFinite(seconds)) {
        return "N/A";
    }

    let remaining = Math.round(seconds);

    const days = Math.floor(remaining / 86400);
    remaining %= 86400;

    const hours = Math.floor(remaining / 3600);
    remaining %= 3600;

    const minutes = Math.floor(remaining / 60);
    const secs = remaining % 60;

    const parts = [];

    if (days > 0) parts.push(days + " day");
    if (hours > 0) parts.push(hours + " hr");
    if (minutes > 0) parts.push(minutes + " min");

    if (secs > 0 || parts.length === 0) {
        parts.push(secs + " sec");
    }

    return parts.join(" ");
}

// Display statistics cards.
function displayRecoveryStats(stats) {

    document.getElementById("averageRecoveryTime").textContent =
        formatDuration(stats.averageSeconds);

    document.getElementById("lastRecoveryTime").textContent =
        formatDuration(stats.lastRecoverySeconds);

    document.getElementById("recoverySuccessRate").textContent =
        stats.successRate === null
            ? "N/A"
            : stats.successRate.toFixed(1) + "%";
}

// Display recovery history table.
function displayEvents(events) {

    const table = document.getElementById("eventTable");

    table.replaceChildren();

    if (!events.length) {

        const row = document.createElement("tr");
        const cell = document.createElement("td");

        cell.colSpan = 5;
        cell.className = "text-center py-4";
        cell.textContent = "No recovery events recorded yet.";

        row.appendChild(cell);
        table.appendChild(row);

        return;
    }

    [...events]
        .sort((a, b) => {
            const timeA = getEventTime(a);
            const timeB = getEventTime(b);

            if (timeA === null && timeB === null) {
                return Number(b.id) - Number(a.id);
            }

            if (timeA === null) return 1;
            if (timeB === null) return -1;

            return timeB - timeA || Number(b.id) - Number(a.id);
        })
        .forEach(event => {

            const row = document.createElement("tr");

            const values = [
                event.id,
                event.containerName,
                event.eventType,
                event.message,
                getEventTime(event) !== null
                    ? new Date(event.eventTime).toLocaleString()
                    : "N/A"
            ];

            values.forEach((value, index) => {

                const cell = document.createElement("td");

                if (index === 2) {

                    const badge = document.createElement("span");

                    badge.classList.add("event-badge");

                    if (event.eventType === "FAILURE") {
                        badge.classList.add("event-failure");
                    } else if (event.eventType === "RECOVERY") {
                        badge.classList.add("event-recovery");
                    } else {
                        badge.classList.add("event-other");
                    }

                    badge.textContent = value ?? "Unknown";

                    cell.appendChild(badge);

                } else {

                    cell.textContent = value ?? "";
                }

                row.appendChild(cell);
            });

            table.appendChild(row);
        });
}

// Load dashboard data.
async function loadDashboard() {

    if (dashboardLoading) return;

    dashboardLoading = true;

    try {

        const response = await fetch(API_URL, {
            cache: "no-store"
        });

        if (!response.ok) {
            throw new Error("Recovery history API returned an error.");
        }

        const events = await response.json();

        if (!Array.isArray(events)) {
            throw new Error("Invalid recovery history response.");
        }

        const stats = calculateRecoveryStats(events);

        // Update dashboard cards.
        document.getElementById("failureCount").textContent =
            stats.failureCount;

        document.getElementById("recoveryCount").textContent =
            stats.recoveryCount;

        displayRecoveryStats(stats);

        // Update recovery history.
        displayEvents(events);

        document.getElementById("lastUpdated").textContent =
            "Updated: " + new Date().toLocaleTimeString();

        showAlert(
            "Connected. Dashboard data updated.",
            "success"
        );

    } catch (error) {

        showAlert(
            "Cannot load recovery history. Check Spring Boot on port 8080.",
            "danger"
        );

        console.error("Recovery history error:", error);

    } finally {

        dashboardLoading = false;
    }

    // Check application health.
    try {

        const response = await fetch(HEALTH_URL, {
            cache: "no-store"
        });

        if (!response.ok) {
            throw new Error("Application status API returned an error.");
        }

        const status = (await response.text()).trim();

        const statusElement = document.getElementById("appStatus");

        statusElement.textContent = status;

        statusElement.classList.remove(
            "status-healthy",
            "status-unhealthy",
            "status-unknown"
        );

        if (status.toLowerCase() === "healthy") {

            statusElement.classList.add("status-healthy");

        } else if (
            status.toLowerCase() === "unhealthy" ||
            status.toLowerCase() === "unreachable"
        ) {

            statusElement.classList.add("status-unhealthy");

        } else {

            statusElement.classList.add("status-unknown");
        }

    } catch (error) {

        const statusElement = document.getElementById("appStatus");

        statusElement.textContent = "Unknown";

        statusElement.classList.remove(
            "status-healthy",
            "status-unhealthy"
        );

        statusElement.classList.add("status-unknown");

        console.error("Application status error:", error);
    }
}

// Simulate Docker container failure.
async function simulateFailure() {

    if (simulationRunning) return;

    const confirmed = confirm(
        "This will stop the self-healing-test Docker container temporarily. " +
        "The monitor should restart it automatically. Continue?"
    );

    if (!confirmed) return;

    simulationRunning = true;

    const button = document.getElementById("simulateButton");

    button.disabled = true;
    button.textContent = "Simulating...";

    try {

        showAlert(
            "Simulating failure. Waiting for recovery...",
            "warning"
        );

        const response = await fetch(SIMULATION_URL, {
            method: "POST"
        });

        const message = await response.text();

        if (!response.ok) {
            throw new Error(message || "Failure simulation failed.");
        }

        showAlert(
            "Failure triggered. Waiting for automatic recovery...",
            "warning"
        );

        // Wait for monitoring and automatic recovery.
        await new Promise(resolve => setTimeout(resolve, 15000));

        await loadDashboard();

    } catch (error) {

        showAlert(
            "Could not simulate failure: " + error.message,
            "danger"
        );

        console.error("Simulation error:", error);

    } finally {

        simulationRunning = false;

        button.disabled = false;
        button.textContent = "Simulate Failure";
    }
}

// Initial dashboard loading.
loadDashboard();

// Refresh dashboard every 10 seconds.
setInterval(loadDashboard, 10000);
