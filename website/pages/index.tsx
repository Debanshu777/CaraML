import { readFile } from "node:fs/promises";
import Head from "next/head";
import Script from "next/script";
import type { InferGetStaticPropsType } from "next";
import { Header, Footer, Demo } from "../components/Navigation";
import { Hero, Tour } from "../components/Journey";
import { Comparison, Connections, Privacy, Planner, Platforms, Questions, Closing } from "../components/Sections";
import { Catalog } from "../components/Catalog";

// This one-page export uses native links and a small progressive enhancement
// module. CI checks the HTML so a Next upgrade cannot silently add hydration.
export const config = { unstable_runtimeJS: false };

const canonical = "https://debanshu777.github.io/CaraML/";
const repo = "https://github.com/Debanshu777/CaraML";
const title = "CaraML · Offline AI chat and images for Android, iOS and desktop";
const description = "Run AI models on your own device. Chat offline, generate images, dictate questions on mobile and find past conversations by topic with CaraML.";
const image = canonical + "assets/tour-preview.jpg";
const imageAlt = "CaraML chat on a phone with the coral mascot and a ribbon of color.";

export async function getStaticProps() {
  const revision = process.env.CARAML_DOCS_REVISION || "main";
  if (!/^(main|[0-9a-f]{40})$/.test(revision)) throw new Error("Invalid CARAML_DOCS_REVISION");
  const horizon = await readFile("art/horizon.svg", "utf8");
  return { props: { horizon, revision } };
}

export default function Home({ horizon, revision }: InferGetStaticPropsType<typeof getStaticProps>) {
  const source = repo + "/tree/" + revision;
  const schema = {
    "@context": "https://schema.org",
    "@type": "SoftwareSourceCode",
    name: "CaraML",
    description,
    url: canonical,
    image,
    codeRepository: repo,
    programmingLanguage: ["Kotlin", "C++", "Swift"],
    runtimePlatform: ["Android", "iOS", "JVM"],
    license: repo + "/blob/" + revision + "/LICENSE",
    author: { "@type": "Person", name: "Debanshu Datta", url: "https://github.com/Debanshu777" },
    targetProduct: {
      "@type": "SoftwareApplication",
      name: "CaraML",
      applicationCategory: "ProductivityApplication",
      operatingSystem: ["Android", "iOS", "macOS", "Linux"],
      featureList: ["Offline chat", "Image generation", "Local chat search", "Mobile dictation", "English read-aloud"],
      screenshot: canonical + "assets/screenshots/pixel-welcome.png",
      softwareHelp: { "@type": "TechArticle", name: "CaraML documentation", url: canonical + "docs/" },
    },
  };
  return (
    <>
      <Head>
        <title>{title}</title>
        <meta name="description" content={description} />
        <meta name="robots" content="index,follow,max-image-preview:large" />
        <link rel="canonical" href={canonical} />
        <meta property="og:type" content="website" />
        <meta property="og:site_name" content="CaraML" />
        <meta property="og:title" content={title} />
        <meta property="og:url" content={canonical} />
        <meta property="og:description" content={description} />
        <meta property="og:image" content={image} />
        <meta property="og:image:width" content="1200" />
        <meta property="og:image:height" content="630" />
        <meta property="og:image:alt" content={imageAlt} />
        <meta name="twitter:card" content="summary_large_image" />
        <meta name="twitter:title" content={title} />
        <meta name="twitter:description" content={description} />
        <meta name="twitter:image" content={image} />
        <meta name="twitter:image:alt" content={imageAlt} />
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(schema).replace(/</g, "\\u003c") }} />
      </Head>
      <a className="skip" href="#main">Skip to content</a>
      <Header source={source} />
      <main id="main" tabIndex={-1}>
        <div className="journey">
          <Hero horizon={horizon} />
          <Tour>
            <Catalog />
            <Comparison />
            <Connections />
            <Privacy />
          </Tour>
        </div>
        <Planner />
        <Platforms />
        <Questions />
        <Closing />
      </main>
      <Footer source={source} />
      <Demo />
      {process.env.NODE_ENV === "development" && <Script type="module" src="landing/home.js" />}
    </>
  );
}
