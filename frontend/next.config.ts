import type { NextConfig } from "next";
import { backendOrigin } from "./lib/backendOrigin";

const config: NextConfig = {
  async rewrites() {
    return {
      fallback: [{ source: "/api/:path*", destination: `${backendOrigin}/api/:path*` }],
    };
  },
};

export default config;
