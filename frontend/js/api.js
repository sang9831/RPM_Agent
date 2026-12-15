// 서버 API 호출
const Api = {
  async request(path, options = {}) {
    const res = await fetch(`${window.APP_CONFIG.API_BASE}${path}`, {
      headers: { "Content-Type": "application/json" },
      ...options,
    });
    if (!res.ok) throw new Error(`API ${res.status}`);
    return res.json();
  },

  /** messages: [{ role: "user" | "assistant", content: "..." }] */
  chat(messages) {
    return this.request("/chat", { method: "POST", body: JSON.stringify({ messages }) });
  },

  courses() {
    return this.request("/courses");
  },

  rpm() {
    return this.request("/rpm");
  },

  submitGearDrop(payload) {
    return this.request("/gear-drops", { method: "POST", body: JSON.stringify(payload) });
  },
};
