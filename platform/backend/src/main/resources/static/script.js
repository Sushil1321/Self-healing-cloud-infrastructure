const API_BASE = "/api";
const TOKEN_KEY = "selfHealingToken";
const TOKEN_EXPIRY_KEY = "selfHealingTokenExpiry";
const USER_KEY = "selfHealingUser";

let dashboardLoading = false;
let deployments = [];
let recoveryEvents = [];

function currentToken() {
    const token = localStorage.getItem(TOKEN_KEY);
    const expiry = Number(localStorage.getItem(TOKEN_EXPIRY_KEY) || 0);
    if (!token || !expiry || Date.now() >= expiry) {
        clearSession();
        return null;
    }
    return token;
}

function clearSession() {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(TOKEN_EXPIRY_KEY);
    localStorage.removeItem(USER_KEY);
}

function setAlert(elementId, message, type, visible = true) {
    const element = document.getElementById(elementId);
    element.textContent = message;
    element.className = `alert alert-${type}`;
    element.hidden = !visible;
}

async function apiRequest(path, options = {}, authenticated = true) {
    const headers = new Headers(options.headers || {});
    if (options.body && !headers.has("Content-Type")) {
        headers.set("Content-Type", "application/json");
    }
    if (authenticated) {
        const token = currentToken();
        if (!token) {
            showAuth("login");
            throw new Error("Your session expired. Please sign in again.");
        }
        headers.set("Authorization", `Bearer ${token}`);
    }

    const response = await fetch(`${API_BASE}${path}`, {
        ...options,
        headers,
        cache: "no-store"
    });

    const contentType = response.headers.get("content-type") || "";
    let result = null;
    if (contentType.includes("application/json")) {
        result = await response.json();
    } else {
        result = await response.text();
    }

    if (!response.ok) {
        if (response.status === 401 && authenticated) {
            clearSession();
            showAuth("login");
        }
        const detail = result && typeof result === "object"
            ? result.detail || result.message || result.title
            : result;
        throw new Error(detail || `Request failed (${response.status}).`);
    }

    return result;
}

function showAuth(mode, message = "", type = "info") {
    const isRegister = mode === "register";
    document.getElementById("authView").hidden = false;
    document.getElementById("dashboardView").hidden = true;
    document.getElementById("accountBar").hidden = true;
    document.getElementById("loginForm").hidden = isRegister;
    document.getElementById("registerForm").hidden = !isRegister;
    document.getElementById("authTitle").textContent = isRegister ? "Create account" : "Sign in";
    document.getElementById("authSwitchText").textContent = isRegister ? "Already have an account?" : "New here?";
    document.getElementById("authSwitchButton").textContent = isRegister ? "Sign in" : "Create an account";
    setAlert("authAlert", message, type, Boolean(message));
}

function showDashboard() {
    document.getElementById("authView").hidden = true;
    document.getElementById("dashboardView").hidden = false;
    document.getElementById("accountBar").hidden = false;
    const user = JSON.parse(localStorage.getItem(USER_KEY) || "{}");
    document.getElementById("signedInUser").textContent = user.name || user.email || "Signed in";
}

function getEventTime(event) {
    const time = new Date(event.eventTime).getTime();
    return Number.isFinite(time) ? time : null;
}

function calculateRecoveryStats(events) {
    const chronological = [...events].sort((a, b) => {
        const timeA = getEventTime(a) ?? 0;
        const timeB = getEventTime(b) ?? 0;
        return timeA - timeB || Number(a.id) - Number(b.id);
    });
    const failures = chronological.filter(event => event.eventType === "FAILURE");
    const recoveries = chronological.filter(event => event.eventType === "RECOVERY");
    const pending = new Map();
    const durations = [];

    for (const event of chronological) {
        const key = event.deploymentId || event.containerName || "unknown";
        if (!pending.has(key)) pending.set(key, []);
        const failuresForApp = pending.get(key);
        if (event.eventType === "FAILURE") {
            failuresForApp.push(event);
        } else if (event.eventType === "RECOVERY" && failuresForApp.length > 0) {
            const failure = failuresForApp.pop();
            const start = getEventTime(failure);
            const end = getEventTime(event);
            if (start !== null && end !== null && end >= start) durations.push((end - start) / 1000);
            failuresForApp.length = 0;
        }
    }

    return {
        failures: failures.length,
        recoveries: recoveries.length,
        successRate: failures.length ? (recoveries.length / failures.length) * 100 : null,
        averageSeconds: durations.length
            ? durations.reduce((sum, value) => sum + value, 0) / durations.length
            : null
    };
}

function setStats() {
    const stats = calculateRecoveryStats(recoveryEvents);
    const running = deployments.filter(item => item.status === "RUNNING").length;
    document.getElementById("deploymentCount").textContent = deployments.length;
    document.getElementById("runningCount").textContent = `${running} / ${deployments.length}`;
    document.getElementById("recoverySuccessRate").textContent = stats.successRate === null
        ? "N/A"
        : `${stats.successRate.toFixed(1)}%`;
}

function makeButton(label, action, deploymentId, className) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = className;
    button.textContent = label;
    button.dataset.action = action;
    button.dataset.id = deploymentId;
    return button;
}

function renderDeployments() {
    const table = document.getElementById("deploymentTable");
    table.replaceChildren();

    if (!deployments.length) {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 5;
        cell.className = "text-center py-4 text-secondary";
        cell.textContent = "No deployments yet. Use the form above to deploy a repository.";
        row.appendChild(cell);
        table.appendChild(row);
        return;
    }

    for (const deployment of deployments) {
        const row = document.createElement("tr");
        const nameCell = document.createElement("td");
        nameCell.className = "fw-semibold";
        nameCell.textContent = deployment.name;

        const statusCell = document.createElement("td");
        const status = document.createElement("span");
        status.className = `status-pill status-${String(deployment.status).toLowerCase()}`;
        status.textContent = deployment.status;
        statusCell.appendChild(status);

        const addressCell = document.createElement("td");
        if (deployment.status === "RUNNING") {
            const link = document.createElement("a");
            link.href = deployment.url;
            link.target = "_blank";
            link.rel = "noopener noreferrer";
            link.textContent = deployment.url;
            addressCell.appendChild(link);
        } else {
            addressCell.textContent = deployment.url;
        }

        const repositoryCell = document.createElement("td");
        const repositoryLink = document.createElement("a");
        repositoryLink.href = deployment.repositoryUrl;
        repositoryLink.target = "_blank";
        repositoryLink.rel = "noopener noreferrer";
        repositoryLink.textContent = deployment.repositoryUrl;
        repositoryCell.appendChild(repositoryLink);

        const actionsCell = document.createElement("td");
        actionsCell.className = "action-cell";
        actionsCell.appendChild(makeButton("History", "history", deployment.id, "btn btn-sm btn-outline-primary"));
        actionsCell.appendChild(makeButton("Logs", "logs", deployment.id, "btn btn-sm btn-outline-secondary"));
        if (deployment.status === "RUNNING" || deployment.status === "BUILDING") {
            actionsCell.appendChild(makeButton("Stop", "stop", deployment.id, "btn btn-sm btn-outline-danger"));
        }

        row.append(nameCell, statusCell, addressCell, repositoryCell, actionsCell);
        table.appendChild(row);
    }
}

function renderEventFilter() {
    const select = document.getElementById("eventDeploymentFilter");
    const previous = select.value;
    select.replaceChildren();
    const all = document.createElement("option");
    all.value = "";
    all.textContent = "All applications";
    select.appendChild(all);

    for (const deployment of deployments) {
        const option = document.createElement("option");
        option.value = String(deployment.id);
        option.textContent = deployment.name;
        select.appendChild(option);
    }
    if ([...select.options].some(option => option.value === previous)) select.value = previous;
}

function renderEvents() {
    const table = document.getElementById("eventTable");
    table.replaceChildren();
    const selectedId = document.getElementById("eventDeploymentFilter").value;
    const filtered = recoveryEvents.filter(event => !selectedId || String(event.deploymentId) === selectedId);

    if (!filtered.length) {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 5;
        cell.className = "text-center py-4 text-secondary";
        cell.textContent = "No recovery events recorded for this selection.";
        row.appendChild(cell);
        table.appendChild(row);
        return;
    }

    for (const event of [...filtered].sort((a, b) => (getEventTime(b) || 0) - (getEventTime(a) || 0))) {
        const row = document.createElement("tr");
        const values = [event.id, event.containerName, event.eventType, event.message,
            getEventTime(event) === null ? "N/A" : new Date(event.eventTime).toLocaleString()];
        values.forEach((value, index) => {
            const cell = document.createElement("td");
            if (index === 2) {
                const badge = document.createElement("span");
                badge.className = `event-badge event-${String(value).toLowerCase().replaceAll("_", "-")}`;
                badge.textContent = value;
                cell.appendChild(badge);
            } else {
                cell.textContent = value ?? "";
            }
            row.appendChild(cell);
        });
        table.appendChild(row);
    }
}

async function loadDashboard() {
    if (dashboardLoading) return;
    if (!currentToken()) {
        showAuth("login", "Your session expired. Please sign in again.", "info");
        return;
    }
    dashboardLoading = true;
    try {
        const [deploymentData, eventData] = await Promise.all([
            apiRequest("/deployments"),
            apiRequest("/recovery-events")
        ]);
        deployments = Array.isArray(deploymentData) ? deploymentData : [];
        recoveryEvents = Array.isArray(eventData) ? eventData : [];
        setStats();
        renderDeployments();
        renderEventFilter();
        renderEvents();
        setAlert("dashboardAlert", "Dashboard updated.", "success");
    } catch (error) {
        setAlert("dashboardAlert", error.message || "Could not load dashboard data.", "danger");
    } finally {
        dashboardLoading = false;
    }
}

async function handleLogin(event) {
    event.preventDefault();
    const button = event.currentTarget.querySelector("button[type=submit]");
    button.disabled = true;
    try {
        const result = await apiRequest("/auth/login", {
            method: "POST",
            body: JSON.stringify({
                email: document.getElementById("loginEmail").value.trim(),
                password: document.getElementById("loginPassword").value
            })
        }, false);
        localStorage.setItem(TOKEN_KEY, result.token);
        localStorage.setItem(TOKEN_EXPIRY_KEY, String(Date.now() + result.expiresInMillis));
        localStorage.setItem(USER_KEY, JSON.stringify({ name: result.name, email: result.email }));
        showDashboard();
        await loadDashboard();
    } catch (error) {
        setAlert("authAlert", error.message || "Sign in failed.", "danger");
    } finally {
        button.disabled = false;
    }
}

async function handleRegistration(event) {
    event.preventDefault();
    const button = event.currentTarget.querySelector("button[type=submit]");
    button.disabled = true;
    try {
        const result = await apiRequest("/auth/register", {
            method: "POST",
            body: JSON.stringify({
                name: document.getElementById("registerName").value.trim(),
                email: document.getElementById("registerEmail").value.trim(),
                password: document.getElementById("registerPassword").value
            })
        }, false);
        document.getElementById("loginEmail").value = document.getElementById("registerEmail").value.trim();
        document.getElementById("loginPassword").value = "";
        document.getElementById("registerForm").reset();
        showAuth("login", result.message || "Account created. Sign in to continue.", "success");
    } catch (error) {
        setAlert("authAlert", error.message || "Registration failed.", "danger");
    } finally {
        button.disabled = false;
    }
}

async function handleDeployment(event) {
    event.preventDefault();
    const button = document.getElementById("deployButton");
    button.disabled = true;
    button.textContent = "Building and deploying...";
    setAlert("dashboardAlert", "Deployment started. A Docker build can take a few minutes.", "info");
    try {
        const result = await apiRequest("/deployments", {
            method: "POST",
            body: JSON.stringify({
                name: document.getElementById("deployName").value.trim(),
                repositoryUrl: document.getElementById("repositoryUrl").value.trim(),
                buildContext: document.getElementById("buildContext").value.trim() || ".",
                hostPort: Number(document.getElementById("hostPort").value),
                containerPort: Number(document.getElementById("containerPort").value),
                healthPath: document.getElementById("healthPath").value.trim() || "/health"
            })
        });
        document.getElementById("deployForm").reset();
        document.getElementById("buildContext").value = ".";
        document.getElementById("hostPort").value = "8082";
        document.getElementById("containerPort").value = "8081";
        document.getElementById("healthPath").value = "/health";
        setAlert("dashboardAlert", `${result.name} is running at ${result.url}`, "success");
        await loadDashboard();
    } catch (error) {
        setAlert("dashboardAlert", error.message || "Deployment failed.", "danger");
        await loadDashboard();
    } finally {
        button.disabled = false;
        button.textContent = "Clone, build, and deploy";
    }
}

async function handleDeploymentAction(event) {
    const button = event.target.closest("button[data-action]");
    if (!button) return;
    const deployment = deployments.find(item => String(item.id) === button.dataset.id);
    if (!deployment) return;

    if (button.dataset.action === "history") {
        document.getElementById("eventDeploymentFilter").value = String(deployment.id);
        renderEvents();
        document.querySelector("#eventTable").scrollIntoView({ behavior: "smooth", block: "center" });
        return;
    }

    if (button.dataset.action === "logs") {
        document.getElementById("logsTitle").textContent = `${deployment.name} deployment logs`;
        document.getElementById("deploymentLogs").textContent = deployment.logs || "No logs recorded.";
        document.getElementById("logsCard").hidden = false;
        document.getElementById("logsCard").scrollIntoView({ behavior: "smooth", block: "start" });
        return;
    }

    if (button.dataset.action === "stop") {
        if (!window.confirm(`Stop ${deployment.name}? You can view its history afterward.`)) return;
        button.disabled = true;
        try {
            await apiRequest(`/deployments/${deployment.id}`, { method: "DELETE" });
            setAlert("dashboardAlert", `${deployment.name} was stopped.`, "success");
            await loadDashboard();
        } catch (error) {
            setAlert("dashboardAlert", error.message || "Could not stop deployment.", "danger");
            button.disabled = false;
        }
    }
}

document.getElementById("loginForm").addEventListener("submit", handleLogin);
document.getElementById("registerForm").addEventListener("submit", handleRegistration);
document.getElementById("deployForm").addEventListener("submit", handleDeployment);
document.getElementById("deploymentTable").addEventListener("click", handleDeploymentAction);
document.getElementById("eventDeploymentFilter").addEventListener("change", renderEvents);
document.getElementById("refreshButton").addEventListener("click", loadDashboard);
document.getElementById("closeLogsButton").addEventListener("click", () => {
    document.getElementById("logsCard").hidden = true;
});
document.getElementById("logoutButton").addEventListener("click", () => {
    clearSession();
    showAuth("login", "You have signed out.", "info");
});
document.getElementById("authSwitchButton").addEventListener("click", () => {
    const isLoginVisible = !document.getElementById("loginForm").hidden;
    showAuth(isLoginVisible ? "register" : "login");
});

if (currentToken()) {
    showDashboard();
    loadDashboard();
} else {
    showAuth("login");
}

window.setInterval(() => {
    if (currentToken()) loadDashboard();
}, 10000);
