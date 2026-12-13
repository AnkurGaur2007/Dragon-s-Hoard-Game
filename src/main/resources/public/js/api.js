import { API_BASE } from "./config.js";

export class ApiError extends Error {
  constructor(message, { status = 0, code = "NETWORK", details = null } = {}) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

function fail(message, extra) {
  throw new ApiError(message, extra);
}

export function createApi(base = API_BASE) {
  async function request(path, options = {}) {
    let response;
    try {
      response = await fetch(base + path, {
        headers: { Accept: "application/json", ...(options.headers || {}) },
        signal: AbortSignal.timeout(20000),
        ...options
      });
    } catch (error) {
      fail("The server did not answer. Check that it is running.", { code: "NETWORK" });
    }

    let body = null;
    try {
      body = await response.json();
    } catch (error) {
      fail("The server sent an answer that is not readable.", { status: response.status, code: "BAD_RESPONSE" });
    }
    if (!body || body.ok !== true) {
      const error = (body && body.error) || {};
      fail(error.message || "The request failed.", {
        status: response.status,
        code: error.code || "ERROR",
        details: error.details || null
      });
    }
    return body.data;
  }

  return {
    meta() {
      return request("/api/meta");
    },
    levels() {
      return request("/api/levels");
    },
    catalog() {
      return request("/api/catalog");
    },
    demo() {
      return request("/api/demo");
    },
    level(id) {
      return request("/api/levels/" + encodeURIComponent(id));
    },
    solution(id) {
      return request("/api/levels/" + encodeURIComponent(id) + "/solution");
    },
    submit(id, placements) {
      return request("/api/levels/" + encodeURIComponent(id) + "/submit", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ placements })
      });
    },
    random(tier, seed) {
      const query = "?tier=" + encodeURIComponent(tier) + (seed == null ? "" : "&seed=" + encodeURIComponent(seed));
      return request("/api/random" + query);
    },
    daily(date) {
      return request("/api/daily" + (date ? "?date=" + encodeURIComponent(date) : ""));
    }
  };
}
