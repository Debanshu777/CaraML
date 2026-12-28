export function Stars() {
  return (
    <svg className="constellation" viewBox="0 0 800 800" fill="none">
      <defs>
        <linearGradient id="orbit" x1="0" y1="0" x2=".5" y2="1">
          <stop stopColor="#e0ddbf" stopOpacity="0"/><stop offset=".43" stopColor="#ece3c7" stopOpacity=".6"/>
          <stop offset="1" stopColor="#d5c4a9" stopOpacity=".05"/>
        </linearGradient>
        <path id="glint" d="M0-20Q1-2 15 0Q1 2 0 20Q-1 2-15 0Q-1-2 0-20"/>
      </defs>
      <g className="orbit">
        <ellipse cx="404" cy="400" rx="405" ry="185" transform="rotate(-39 404 400)" stroke="url(#orbit)"/>
        <circle cx="701" cy="140" r="12" fill="#ff7956"/>
        <circle cx="100" cy="657" r="8" fill="#c5cfa5"/>
        <circle cx="612" cy="135" r="3" fill="#fff1d8"/>
      </g>
      <g fill="#faf1da">
        <use href="#glint" transform="translate(185 171) scale(1.16)"/>
        <use href="#glint" transform="translate(700 539) scale(.95)"/>
        <use href="#glint" transform="translate(648 560) scale(.3)"/>
        <circle cx="244" cy="90" r="2.5"/><circle cx="108" cy="311" r="2.1"/>
        <circle cx="673" cy="659" r="3"/><circle cx="140" cy="239" r="1.3"/>
        <circle cx="739" cy="298" r="2.5"/><circle cx="72" cy="483" r="2.7"/>
        <circle cx="325" cy="742" r="1.6"/><circle cx="626" cy="706" r="1.2"/>
      </g>
      <g fill="#ff8e65">
        <use href="#glint" transform="translate(134 435) scale(.64)"/>
        <use href="#glint" transform="translate(657 681) scale(.44)"/>
        <circle cx="217" cy="198" r="3.5"/><circle cx="676" cy="224" r="2.5"/>
      </g>
      <g fill="#c4d2a2">
        <use href="#glint" transform="translate(653 224) scale(.54)"/>
        <circle cx="144" cy="100" r="4"/><circle cx="752" cy="635" r="3"/>
      </g>
    </svg>
  );
}

export function Ideas() {
  return (
    <div className="ideas" aria-hidden="true">
      <div className="idea postcard">
        <svg viewBox="0 0 120 128" fill="none">
          <rect x="5" y="10" width="110" height="114" rx="6" fill="#b7ae95"/>
          <rect x="4" y="7" width="110" height="114" rx="6" fill="#fffae7"/>
          <clipPath id="print"><rect x="12" y="15" width="94" height="85" rx="2"/></clipPath>
          <g clipPath="url(#print)">
            <rect x="12" y="15" width="94" height="85" fill="#eadcb1"/>
            <circle cx="73" cy="45" r="19" fill="#fa7452"/>
            <path fill="#95ab8b" d="m0 78 30-42 28 33 18-14 30 18v31H0z"/>
            <path fill="#586f58" d="m0 91 40-29 12 5 48-30 20 17v48H0z"/>
            <path fill="#314839" d="M0 57q17-3 43 13c32 19 42-16 73-12v46H0z"/>
            <path fill="#c3d0a8" d="M0 78q46 3 65-2c25-6 31-4 54-4v31H0z"/>
            <path fill="#fff3ce" d="M64 76c52 2 6 10-16 12-20 2-4 3 3 4l37 10H53C38 94-16 91 37 86c55-6 47-7 27-10Z"/>
            <path d="M29 33h20m-5-5h14m26 38h13" stroke="#fff4ce" strokeWidth="2" strokeLinecap="round"/>
          </g>
          <path d="m37 2 46 1.8-1 16-46-1.5 2-4-2-4 2-4z" fill="#d5dcb7" opacity=".83"/>
          <path d="M17 109h32m4 0h8" stroke="#c2b698" strokeWidth="2" strokeLinecap="round"/>
        </svg>
      </div>
      <div className="idea noodles">
        <svg viewBox="0 0 140 130" fill="none">
          <g className="steam" stroke="#fff2cf" strokeWidth="3" strokeLinecap="round">
            <path d="M32 49c6-9-10-12 0-23"/><path d="M52 44c9-11-13-16 0-32"/><path d="M72 42c6-9-10-12-1-23"/>
          </g>
          <path d="m68 76 57-67m-42 66 53-49" stroke="#ffe1a9" strokeWidth="5" strokeLinecap="round"/>
          <rect x="40" y="106" width="54" height="17" rx="7" fill="#df6544"/>
          <path fill="#ff8257" d="M8 67h118q-6 52-58 52T8 67"/>
          <path fill="#ba4c34" d="M116 70q-1 31-40 48 46-5 50-51z"/>
          <ellipse cx="67" cy="68" rx="60" ry="18" fill="#fff2d4"/>
          <ellipse cx="67" cy="68" rx="54" ry="13" fill="#984e31"/>
          <path d="M26 72q5-16 22-5t11-5m-21 13q4-8 18-1t17-8m-9 10q5-4 21-1m-19-6q-1-11 7-9" stroke="#ffcb81" strokeWidth="4" strokeLinecap="round"/>
          <ellipse cx="91" cy="62" rx="18" ry="13" transform="rotate(-22 91 62)" fill="#fff2d4"/>
          <circle cx="92" cy="63" r="8" fill="#ffae3e"/>
          <path d="m40 64 5-5m27 12 7 2m-50-2 4 3m69 0 4-3m-46-7 4-6" stroke="#b7ca89" strokeWidth="4"/>
          <path d="M14 85q52 23 105 0" stroke="#f9ebc6" strokeWidth="3"/>
          <path fill="#ffefcb" d="M67 98q1 8 9 9-8 1-9 9-2-8-9-9 7-1 9-9"/>
        </svg>
      </div>
      <div className="idea aeroplane">
        <svg viewBox="0 0 180 135" fill="none">
          <path d="M4 129c80 9 101-54 73-56C52 71 68 123 126 68" stroke="#fff4d2" opacity=".72" strokeWidth="2" strokeDasharray="5 7" strokeLinecap="round"/>
          <path fill="#f9f0d3" d="m68 34 106-30-32 87-25-32z"/>
          <path fill="#9db190" d="m109 54 65-50-54 59-7 21z"/>
          <path fill="#687956" d="m113 84 7-21 9 10z"/>
          <path fill="#d4dfb5" d="m120 63 54-59-32 87Z"/>
        </svg>
      </div>
    </div>
  );
}

export function Incognito() {
  return (
    <svg className="incognito" viewBox="0 0 500 325" fill="none" aria-hidden="true">
      <ellipse cx="250" cy="180" rx="201" ry="87" stroke="#aab592" strokeOpacity=".45" transform="rotate(-21 250 180)"/>
      <circle cx="431" cy="101" r="10" fill="#bacc9e"/>
      <circle cx="82" cy="270" r="6" fill="#ff805b"/>
      <path d="M83 82q2 23 18 25-16 2-18 25-2-23-18-25 16-2 18-25M412 202q2 14 11 16-9 2-11 16-2-14-11-16 9-2 11-16" fill="#f6f2de"/>
      <g className="spy">
        <rect x="153" y="74" width="194" height="204" rx="78" fill="#cc654a"/>
        <rect x="153" y="74" width="181" height="190" rx="74" fill="#ff805b"/>
        <path d="M229 208q14 23 29 0" stroke="#28211f" strokeWidth="6" strokeLinecap="round"/>
        <g fill="#252421">
          <rect x="194" y="156" width="18" height="30" rx="9"/>
          <rect x="277" y="156" width="18" height="30" rx="9"/>
        </g>
        <g className="hat" fill="#252421">
          <path d="M182 142h125l-21-82q-3-13-19-10l-22 4-24-4q-13-3-17 11z"/>
          <rect x="125" y="129" width="240" height="19" rx="9"/>
          <path d="M191 107h108l6 22H185z" fill="#cbd6a8"/>
        </g>
        <g className="shades" fill="#252421">
          <circle cx="201" cy="172" r="31"/><circle cx="288" cy="172" r="31"/>
          <path d="M218 172q25-20 52 0" stroke="#252421" strokeWidth="8" fill="none"/>
          <path d="m185 176 15-15m-4 21 16-16m62 10 15-15m-4 21 16-16" stroke="#f7f4e4" strokeWidth="6" strokeLinecap="round"/>
        </g>
      </g>
    </svg>
  );
}

export function Coda() {
  return (
    <svg className="coda" viewBox="0 0 1600 540" preserveAspectRatio="none" aria-hidden="true" fill="none">
      <g className="curl">
        <path fill="url(#sage)" opacity=".33" d="M-45 36C290 153 154 484 580 580H210L-45 210Z"/>
        <path fill="url(#sage)" d="M-45 118C253 162 202 544 582 590H434C173 569 107 214-45 286Z"/>
        <path fill="url(#clay)" d="M-45 154C255 201 129 550 584 594H-45V328C100 285 154 510 335 558 161 450 146 277-45 313Z"/>
        <path fill="url(#fold)" d="M-45 216C209 213 129 566 454 574H218Q89 375-45 480Z"/>
        <path stroke="url(#edge)" strokeWidth="2" d="M-45 90C244 162 184 537 620 571M-45 348C114 332 150 548 329 590"/>
        <path stroke="#e1ddac" opacity=".6" d="M-45 11C283 105 181 490 677 581M-45 202C215 217 167 536 444 579"/>
      </g>
      <g className="curl">
        <path fill="url(#fold)" opacity=".32" d="M1650 100C1274 161 1430 465 906 590H1650Z"/>
        <path fill="url(#sage)" d="M1650 187C1344 172 1397 493 1012 594H1650Z"/>
        <path fill="url(#clay)" d="M1650 226C1332 184 1391 535 1020 582H1650Z"/>
        <path fill="url(#fold)" d="M1650 286C1301 228 1492 505 1092 587H1650Z"/>
        <path fill="url(#sage)" d="M1650 409C1448 302 1430 539 1260 548H1650Z"/>
        <path stroke="url(#edge)" strokeWidth="2" d="M1650 160C1335 148 1409 463 961 593M1650 366C1444 252 1438 550 1163 574"/>
        <path stroke="#e1ddac" opacity=".62" d="M1650 63C1264 97 1394 465 960 541M1650 247C1342 223 1391 523 1124 574"/>
      </g>
      <g className="sparkles" fill="#f8eacc">
        <use href="#glint" transform="translate(350 152) scale(.9)"/>
        <use href="#glint" transform="translate(1189 320) scale(.68)"/>
        <circle cx="448" cy="261" r="3"/><circle cx="1234" cy="140" r="3"/>
        <circle cx="1315" cy="194" r="9" fill="#ff875e"/>
        <circle cx="293" cy="281" r="7" fill="#c5d1a8"/>
      </g>
    </svg>
  );
}
