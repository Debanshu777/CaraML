import { Head, Html, Main, NextScript } from "next/document";

export default function Document() {
  return (
    <Html lang="en" id="top">
      <Head>
        <style>{`@media (prefers-reduced-motion: no-preference) {
          @view-transition { navigation: auto; }
          ::view-transition-group(root) { animation-duration: 180ms; }
        }`}</style>
        <meta name="theme-color" content="#181917" />
        <link rel="icon" type="image/svg+xml" href="assets/pal.svg" />
        <link rel="preload" href="landing/bricolage_grotesque_700.woff2" as="font" type="font/woff2" crossOrigin="anonymous" />
        <link rel="preload" href="landing/dm_sans_400.woff2" as="font" type="font/woff2" crossOrigin="anonymous" />
        <link rel="stylesheet" href="landing/main.css" />
      </Head>
      <body>
        <Main />
        <NextScript />
        {process.env.NODE_ENV === "production" && <script type="module" src="landing/home.js" />}
      </body>
    </Html>
  );
}
