import type { NextConfig } from "next";

const backend = process.env.BACKEND_URL ?? "http://localhost:8090";

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  // O navegador chama /api/* no próprio frontend e o Next repassa ao backend: mesma origem, sem CORS.
  // O WebSocket conecta direto no backend (NEXT_PUBLIC_WS_URL), que confere a origem.
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backend}/api/:path*` }];
  },
};

export default nextConfig;
