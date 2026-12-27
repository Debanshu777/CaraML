import { PHASE_DEVELOPMENT_SERVER } from "next/constants.js";

export default function config(phase) {
  const development = phase === PHASE_DEVELOPMENT_SERVER;
  return {
    basePath: "/CaraML",
    trailingSlash: true,
    devIndicators: false,
    poweredByHeader: false,
    ...(development ? {
      skipTrailingSlashRedirect: true,
      // Preserve trailing slashes for MkDocs directory pages, never for files.
      async rewrites() {
        const docs = "http://127.0.0.1:8766/CaraML/";
        return {
          beforeFiles: [{ source: "/livereload/:path*", basePath: false,
            destination: "http://127.0.0.1:8766/livereload/:path*" }],
          fallback: [
            { source: "/:path+/", destination: docs + ":path*/" },
            { source: "/:path+", destination: docs + ":path*" },
          ],
        };
      },
    } : { output: "export" }),
  };
}
