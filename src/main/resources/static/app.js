const byId = (id) => document.getElementById(id);
const state = { view: "products", page: 0, history: null, request: 0 };
const numbers = new Intl.NumberFormat("fr");
const dates = new Intl.DateTimeFormat("fr", { dateStyle: "short", timeStyle: "short" });
const dialog = byId("editor");
const form = byId("editor-form");
const fields = form.elements;
let editing;
let searchTimer;
let sessionRequest;

function element(tag, content, className) {
    const node = document.createElement(tag);
    if (content !== undefined) node.textContent = content;
    if (className) node.className = className;
    return node;
}

async function api(url, options = {}) {
    if (options.method) {
        const session = await sessionRequest;
        options.headers = { ...options.headers, [session.headerName]: session.token };
    }
    let response;
    try {
        response = await fetch(url, options);
    } catch {
        throw new Error("Impossible de joindre l’application. Vérifiez que le serveur est démarré.");
    }
    if (response.status === 401) {
        window.location.replace("/login");
        throw new Error("Votre session a expiré.");
    }
    if (response.status === 403 && options.method) {
        await api("/api/session");
        throw new Error("La session a changé. Rechargez la page avant de réessayer.");
    }
    if (!response.ok) {
        const problem = await response.json().catch(() => ({}));
        throw new Error(problem.detail || "La demande a échoué. Réessayez.");
    }
    return response.json();
}

function notice(message, error = false) {
    const node = byId("notice");
    node.hidden = !message;
    node.textContent = message;
    node.classList.toggle("error", error);
}

function button(label, action, description) {
    const node = element("button", label, "secondary");
    node.type = "button";
    node.setAttribute("aria-label", description);
    node.addEventListener("click", action);
    return node;
}

function productLabel(name, sku) {
    const cell = element("td", undefined, "wrap");
    cell.append(element("span", name, "product-name"), element("span", sku, "sku"));
    return cell;
}

function badgeCell(label, color) {
    const cell = element("td");
    cell.append(element("span", label, "badge " + color));
    return cell;
}

function productRow(product) {
    const row = element("tr");
    const status = product.stock === 0 ? ["En rupture", "rose"] :
        product.stock <= product.alertThreshold ? ["Faible", "amber"] : ["Disponible", "mint"];
    const actions = element("td");
    const buttons = element("div", undefined, "row-actions");
    buttons.append(
        button("Mouvement", () => openEditor("movement", product), "Mouvement pour " + product.name),
        button("Modifier", () => openEditor("edit", product), "Modifier " + product.name),
        button("Historique", () => openView("movements", product), "Historique de " + product.name)
    );
    actions.append(buttons);
    row.append(productLabel(product.name, product.sku), element("td", product.category, "wrap"),
        element("td", numbers.format(product.stock)), element("td", numbers.format(product.alertThreshold)),
        badgeCell(...status), actions);
    return row;
}

function movementRow(movement) {
    const row = element("tr");
    const incoming = movement.direction === "IN";
    row.append(element("td", dates.format(new Date(movement.createdAt))),
        productLabel(movement.productName, movement.sku),
        badgeCell(incoming ? "Entrée" : "Sortie", incoming ? "mint" : "amber"),
        element("td", (incoming ? "+" : "−") + numbers.format(movement.quantity)),
        element("td", numbers.format(movement.resultingStock)),
        element("td", movement.note || "—", "wrap"));
    return row;
}

function replaceRows(rows, emptyMessage) {
    const table = byId("table-content");
    if (rows.length) {
        table.replaceChildren(...rows);
        return;
    }
    const row = element("tr");
    const cell = element("td", emptyMessage, "empty");
    cell.colSpan = 6;
    row.append(cell);
    table.replaceChildren(row);
}

async function refresh() {
    const request = ++state.request;
    const products = state.view === "products";
    const params = new URLSearchParams({ page: state.page, size: 12 });
    if (products) {
        params.set("q", byId("search").value.trim());
        params.set("status", byId("stock-filter").value);
    } else if (state.history) {
        params.set("productId", state.history.id);
    }

    byId("previous").disabled = true;
    byId("next").disabled = true;
    try {
        const [summary, result] = await Promise.all([api("/api/summary"), api("/api/" + state.view + "?" + params)]);
        if (request !== state.request) return;
        if (!result.items.length && state.page > 0) {
            state.page--;
            await refresh();
            return;
        }

        for (const [key, value] of Object.entries(summary)) byId("metric-" + key).textContent = numbers.format(value);
        const emptyMessage = products
            ? "Aucun produit trouvé. Ajoutez un produit ou modifiez les filtres."
            : "Aucun mouvement enregistré.";
        replaceRows(result.items.map(products ? productRow : movementRow), emptyMessage);
        byId("page-number").textContent = "Page " + (result.page + 1);
        byId("previous").disabled = result.page === 0;
        byId("next").disabled = !result.hasNext;
    } catch (error) {
        if (request === state.request) {
            notice(error.message, true);
            replaceRows([], "Chargement indisponible.");
            byId("page-number").textContent = "";
        }
    }
}

function openView(view, product = null) {
    clearTimeout(searchTimer);
    Object.assign(state, { view, history: product, page: 0 });
    const products = view === "products";
    byId("page-title").textContent = products ? "Inventaire" : "Mouvements";
    document.title = byId("page-title").textContent + " · Stock Boutique";
    byId("page-description").textContent = products
        ? "Consultez les quantités et repérez les produits à réapprovisionner."
        : "Consultez les entrées et les sorties de stock.";
    byId("list-title").textContent = products ? "Catalogue produits" : "Historique du stock";
    byId("product-filters").hidden = !products;
    byId("clear-history").hidden = !product;
    byId("history-filter").hidden = !product;
    byId("history-filter").textContent = product ? product.name + " · " + product.sku : "";
    for (const name of ["products", "movements"]) {
        const nav = byId("nav-" + name);
        if (name === view) nav.setAttribute("aria-current", "page");
        else nav.removeAttribute("aria-current");
    }

    const labels = products ? ["Produit", "Catégorie", "En stock", "Seuil", "État", "Actions"]
        : ["Date", "Produit", "Type", "Quantité", "Stock après", "Note"];
    const heading = element("tr");
    for (const label of labels) {
        const cell = element("th", label);
        cell.scope = "col";
        heading.append(cell);
    }
    byId("table-heading").replaceChildren(heading);
    replaceRows([], "Chargement…");
    notice("");
    refresh();
}

function openEditor(mode, product) {
    editing = { mode, product };
    form.reset();
    const movement = mode === "movement";
    byId("editor-title").textContent = movement ? "Enregistrer un mouvement" :
        mode === "edit" ? "Modifier le produit" : "Nouveau produit";
    byId("editor-context").hidden = !movement;
    byId("editor-context").textContent = movement ? product.name + " · Stock actuel " + numbers.format(product.stock) : "";
    for (const [section, visible] of [["product-fields", !movement], ["movement-fields", movement]]) {
        const group = byId(section);
        group.hidden = !visible;
        for (const input of group.querySelectorAll("input, select")) input.disabled = !visible;
    }
    fields.name.value = product?.name ?? "";
    fields.sku.value = product?.sku ?? "";
    fields.category.value = product?.category ?? "";
    fields.alertThreshold.value = product?.alertThreshold ?? 5;
    fields.quantity.value = 1;
    byId("editor-error").hidden = true;
    dialog.showModal();
}

form.addEventListener("submit", async (event) => {
    event.preventDefault();
    const { mode, product } = editing;
    const data = new FormData(form);
    const movement = mode === "movement";
    const endpoint = mode === "create" ? "/api/products" :
        "/api/products/" + product.id + (movement ? "/movements" : "");
    const payload = Object.fromEntries(data);
    const numericField = movement ? "quantity" : "alertThreshold";
    payload[numericField] = Number(payload[numericField]);
    const save = byId("save-editor");
    const cancel = byId("cancel-editor");
    const errorBox = byId("editor-error");
    save.disabled = true;
    cancel.disabled = true;
    errorBox.hidden = true;
    try {
        await api(endpoint, {
            method: mode === "edit" ? "PUT" : "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        });
        dialog.close();
        if (mode === "create") {
            byId("search").value = "";
            byId("stock-filter").value = "ALL";
            openView("products");
        } else {
            refresh();
        }
        notice(movement ? "Mouvement enregistré." : mode === "edit" ? "Produit modifié." : "Produit créé.");
    } catch (error) {
        errorBox.textContent = error.message;
        errorBox.hidden = false;
    } finally {
        save.disabled = false;
        cancel.disabled = false;
    }
});

dialog.addEventListener("cancel", (event) => {
    if (byId("save-editor").disabled) event.preventDefault();
});
byId("cancel-editor").addEventListener("click", () => dialog.close());
byId("new-product").addEventListener("click", () => openEditor("create"));
byId("nav-products").addEventListener("click", () => openView("products"));
byId("nav-movements").addEventListener("click", () => openView("movements"));
byId("clear-history").addEventListener("click", () => openView("movements"));
byId("search").addEventListener("input", () => {
    state.request++;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => {
        state.page = 0;
        refresh();
    }, 200);
});
byId("stock-filter").addEventListener("change", () => {
    clearTimeout(searchTimer);
    state.page = 0;
    refresh();
});
byId("previous").addEventListener("click", () => {
    state.page--;
    refresh();
});
byId("next").addEventListener("click", () => {
    state.page++;
    refresh();
});
sessionRequest = api("/api/session");
sessionRequest.then((session) => {
    byId("account-name").textContent = session.username;
    byId("account-name").title = session.username;
    byId("account-email").hidden = session.hasEmail;
    byId("account-initial").textContent = session.username[0].toUpperCase();
    const token = element("input");
    token.type = "hidden";
    token.name = session.parameterName;
    token.value = session.token;
    byId("logout").append(token);
    byId("logout").hidden = false;
    openView("products");
}).catch((error) => {
    notice(error.message, true);
    byId("new-product").disabled = true;
    byId("previous").disabled = true;
    byId("next").disabled = true;
});
