/** @type {import('next').NextConfig} */
const nextConfig = {
  // Allow a separate local preview to run beside a stale production server.
  distDir: process.env.AURA_NEXT_DIST_DIR || '.next',
  // The PC preview is commonly opened as 127.0.0.1 even though Next starts on localhost.
  // Permit that origin so the dev client can load and hydrate interactive controls.
  allowedDevOrigins: ['127.0.0.1'],
  // Keep type checking enabled by default. The opt-out is only for build
  // sandboxes that deny Next.js's child-process type checker; run `pnpm typecheck` separately there.
  typescript: {
    ignoreBuildErrors: process.env.AURA_SKIP_NEXT_TYPECHECK === '1',
  },
  experimental: {
    cpus: 1,
    workerThreads: true,
    // Next's default Webpack build worker forks a process. Allow restricted
    // local runners to compile inline without changing normal builds.
    webpackBuildWorker: process.env.AURA_NEXT_INLINE_BUILD === '1' ? false : undefined,
  },
  images: {
    unoptimized: true,
  },
}

export default nextConfig
