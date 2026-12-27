import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./tests",
  workers: 1,
  use: {
    baseURL: "http://127.0.0.1:8767/CaraML/",
    viewport: { width: 1366, height: 850 },
  },
  projects: [
    {
      name: "chromium",
      use: { browserName: "chromium", channel: process.env.PLAYWRIGHT_CHANNEL || "chromium" },
    },
    { name: "webkit", use: { browserName: "webkit" } },
  ],
  webServer: {
    command: "python ../tools/docs/preview_site.py --port 8767",
    url: "http://127.0.0.1:8767/CaraML/",
    stderr: "ignore",
  },
});
