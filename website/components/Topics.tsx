// Four branches from KnowledgeGraphUiTest.sample.
const topics = [
  {
    label: "Ocean", chats: ['Coral reefs', 'Sea glass', 'Tide pools', 'Kelp forests'],
    path: "M500 180 C310 180 326 71 152 71",
    picture: <>
      <circle cx="73" cy="24" r="16" fill="#ffb071"/>
      <path d="M3 75C38 66 19 4 64 21 24 25 74 98 97 56 85 96 26 98 3 75Z" fill="#699e98"/>
      <path d="M5 67C31 54 26 8 55 16q14 4 16 16-26-18-37 21T5 67Z" fill="#d3e4c5"/>
      <path d="M5 73C31 67 35 41 38 31 35 84 89 79 97 54 86 85 38 105 5 73Z" fill="#96c7be"/>
      <path d="M20 78Q41 72 42 57m10 19q20 8 36-5m-29-31 3 2" stroke="#fff3d2" strokeWidth="4" strokeLinecap="round"/>
    </>,
  },
  {
    label: "Botany", chats: ['Wildflowers', 'Pollination', 'Fern study', 'Pine needles'],
    path: "M500 180 C688 180 659 71 845 71",
    picture: <>
      <path d="M53 49q-9 14 3 44" stroke="#c6d998" strokeWidth="5" strokeLinecap="round"/>
      <path d="M52 85Q23 86 15 61q27-4 37 24M51 76q30-2 32-26-30 0-32 26" fill="#a9c789"/>
      <g fill="#ff875b">
        {Array.from({ length: 8 }, (_, i) => <ellipse key={i} cx="50" cy="19" rx="10" ry="18" transform={`rotate(${i * 45} 50 35)`}/>)}
      </g>
      <circle cx="50" cy="35" r="14" fill="#ffdd95"/>
      <path d="m44 32 1 2m9-4 1 2m-6 6 3 2" stroke="#bc6941" strokeLinecap="round" strokeWidth="3"/>
    </>,
  },
  {
    label: "Space", chats: ['Solar flares', 'Aurora', 'Moon atlas', 'Night sky'],
    path: "M500 180 C296 180 301 270 108 270",
    picture: <>
      <g transform="rotate(-24 50 50)">
        <ellipse cx="50" cy="50" rx="51" ry="12" stroke="#fbefbd" strokeWidth="5"/>
        <circle cx="50" cy="50" r="34" fill="#ff956f"/>
        <path d="M21 32q26 7 58 0l4 11q-41 6-66 0zM24 71q28 3 52 0c-13 18-40 18-52 0" fill="#cb5d45"/>
        <path d="M-1 50a51 12 0 0 0 102 0" stroke="#fbefbd" strokeWidth="5"/>
      </g>
      <path d="M83 2q1 11 8 12-7 1-8 12-1-11-8-12 7-1 8-12M20 11q.5 7 5 8-4.5.5-5 8-.5-7.5-5-8 4.5-1 5-8" fill="#fbefbd"/>
    </>,
  },
  {
    label: "Cinema", chats: ['Storyboards', 'Long takes', 'Film grain', 'Color timing'],
    path: "M500 180 C697 180 700 270 892 270",
    picture: <>
      <g transform="rotate(10 50 50)">
        <rect x="9" y="36" width="82" height="53" rx="7" fill="#d4ddb8"/>
        <path d="M9 37h82v12H9z" fill="#464b3e"/>
        <path d="m22 37 8 12h12l-8-12zm25 0 8 12h12l-8-12zm25 0 8 12h10l-8-12z" fill="#f5edcf"/>
        <g transform="rotate(-21 9 35)">
          <rect x="9" y="21" width="82" height="14" rx="3" fill="#ff875b"/>
          <path d="m23 21-8 14h12l8-14zm25 0-8 14h12l8-14zm25 0-8 14h12l8-14z" fill="#ffeac1"/>
        </g>
        <path d="M42 56v24l21-12z" fill="#43483c"/>
      </g>
    </>,
  },
];

export function Topics() {
  return (
    <div className="topics" hidden>
      <svg className="branches" viewBox="0 0 1000 360" preserveAspectRatio="none" fill="none" aria-hidden="true">
        {topics.map(({label, path}) => <path key={label} d={path} pathLength="1" className={label === "Botany" ? "selected" : ""} />)}
      </svg>
      <div className="topics-controls" role="group" aria-label="Choose a sample topic">
        {topics.map(({label, picture}) => (
          <button key={label} className="topic" type="button"
            data-src={`assets/previews/${label.toLowerCase()}.mp4`}
            data-poster={`assets/previews/${label.toLowerCase()}.webp`}
            aria-pressed={label === "Botany"} aria-controls={"chats-" + label.toLowerCase()}>
            <svg viewBox="0 0 100 100" fill="none" aria-hidden="true">{picture}</svg>
            {label}
          </button>
        ))}
      </div>
      <div className="topic-stack">
        <div className="graph-screen">
          <img src="assets/previews/botany.webp" width="390" height="760" loading="lazy" alt="" />
        </div>
        <div className="notes" aria-live="polite" aria-atomic="true">
          {topics.map(({label, chats}) => (
            <div key={label} id={"chats-" + label.toLowerCase()} hidden={label !== "Botany"}>
              <strong>{label} · {chats[0]} selected</strong>
              {label === "Botany" && <p>Field notes on meadow flowers and their pollinators.</p>}
              <ul>{chats.map(title => <li key={title}>{title}</li>)}</ul>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
