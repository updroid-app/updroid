// Builds UpDroid's website into an output folder: a copy of site/, plus pages made from the Markdown in
// docs/: the guide (/guide/), the privacy policy (/privacy/) and support (/support/), and 404.html.
// The same pattern as the sister apps' sites (Desktop Postcard's build-site.mjs, Cutout's build-guide.mjs).
// The pages reuse site/index.html's styles, header, footer and theme switch, so they always match the site.
// Run by .github/workflows/website.yml, or locally to preview:
//   npm ci && node scripts/build-site.mjs <output folder> [version]
// MARKED can name another folder of the marked package (default node_modules/marked, from package-lock.json).
// SITE can override the site's address (https://updroid.app) in canonical and link-preview URLs,
// for example to preview link cards from a local server.
// GUIDE_DOCS can name another docs/ folder for the guide (the workflow uses the latest release's, so the
// guide matches the downloads); privacy and support always come from this checkout (main), so a change
// to them goes live without waiting for a release. marked (MIT) is installed only for this step.
// It ends by checking the pages it wrote and fails on a broken link, image or anchor between them.
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const out = process.argv[2], version = process.argv[3] || '0.0.0';
if (!out) { console.error('usage: node scripts/build-site.mjs <output folder> [version]'); process.exit(1); }
const root = path.resolve(import.meta.dirname, '..');
const markedDir = process.env.MARKED || path.join(root, 'node_modules/marked');
const { Marked, TextRenderer } = await import(pathToFileURL(path.join(markedDir, 'lib/marked.esm.js')).href);
// Plain text for heading ids, like GitHub's: inline HTML tags and images leave nothing
class PlainText extends TextRenderer { html() { return ''; } image() { return ''; } }
const plainText = new PlainText();

const guideDocs = process.env.GUIDE_DOCS || path.join(root, 'docs');
const SITE = (process.env.SITE || 'https://updroid.app').replace(/\/$/, '');

// The home page, with the version and the site's address filled in
fs.cpSync(path.join(root, 'site'), out, { recursive: true });
const homeFile = path.join(out, 'index.html');
const site = fs.readFileSync(homeFile, 'utf8').replaceAll('\r\n', '\n').replaceAll('__VERSION__', version).replaceAll('__SITE__', SITE);
if (/__(VERSION|SITE)__/.test(site)) throw new Error('placeholder left');
fs.writeFileSync(homeFile, site);

const between = (s, a, b) => { const i = s.indexOf(a), j = s.indexOf(b, i); if (i < 0 || j < 0) throw new Error(`site/index.html: no ${a}…${b}`); return s.slice(i, j + b.length); };
// Pieces of the home page, with links made to work one folder down (/guide/, /privacy/, /support/)
const oneDown = (html, here) => html
  .replace(/href="#"/g, 'href="../"')
  .replace(/href="#(?!main")([^"]+)"/g, 'href="../#$1"') // #main stays: each page has its own <main id="main"> for "Skip to content"
  .replace(/src="images\//g, 'src="../images/')
  .replace(/href="(guide|privacy|support)\/"/g, (m, p) => (p === here ? 'href="./" aria-current="page"' : `href="../${p}/"`));
const style = between(site, '<style>', '</style>');
const theme = between(site, '  // Light / dark switch', '  })();');
const preTheme = between(site, '<script>try {', '</script>');
// The home page's share picture, for links to the other pages too
const shareImage = between(site, '<meta property="og:image" ', '">\n<meta name="twitter:card"').replace(/\n<meta name="twitter:card"$/, '');
const docStyle = `
  /* Pages made from docs/ (scripts/build-site.mjs) */
  .page { padding-top: 48px; padding-bottom: 96px; }
  .doc { max-width: 72ch; }
  .doc h1 { font-size: clamp(32px, 4vw, 44px); line-height: 1.1; letter-spacing: -.02em; margin: 0 0 20px; max-width: none; text-align: left; }
  .doc[data-page="privacy"] h1 + p { color: var(--muted); margin-top: -8px; } /* the effective date, under the title */
  .doc h2 { font-size: 26px; letter-spacing: -.01em; margin: 56px 0 14px; }
  .doc h3 { font-size: 19px; margin: 32px 0 10px; }
  .doc ul, .doc ol { padding-left: 22px; }
  .doc li { margin: 4px 0; }
  .doc code { font: 13.5px/1.4 ui-monospace, "SF Mono", Consolas, monospace; background: var(--bg-soft); border: 1px solid var(--line); border-radius: 6px; padding: 1px 5px; overflow-wrap: anywhere; }
  .doc table { border-collapse: collapse; width: 100%; margin: 12px 0 20px; font-size: 15px; }
  .doc th, .doc td { text-align: left; padding: 8px 12px; border-bottom: 1px solid var(--line); vertical-align: top; }
  .doc th { font-weight: 600; background: var(--bg-soft); }
  .doc td:nth-child(2) { white-space: nowrap; }
  .doc img { display: block; max-width: 100%; height: auto; border-radius: 12px; border: 1px solid var(--line); box-shadow: var(--shadow); margin: 8px 0; }
  .doc .nowrap { white-space: nowrap; }
  .doc .inline-toc { display: none; }
  @media (max-width: 900px) { .page { padding-top: 32px; } .doc .inline-toc { display: block; } }
  .guide { display: grid; grid-template-columns: 220px minmax(0, 1fr); gap: 56px; align-items: start; }
  .guide nav.toc { position: sticky; top: 88px; max-height: calc(100vh - 112px); overflow-y: auto; font-size: 14px; }
  .guide nav.toc p { margin: 0 0 10px; font-weight: 600; }
  .guide nav.toc ol { list-style: none; margin: 0; padding: 0; }
  .guide nav.toc a { display: block; padding: 4px 0; color: var(--muted); text-decoration: none; }
  .guide nav.toc a:hover { color: var(--text); text-decoration: none; }
  .guide nav.toc a.here { color: var(--link); font-weight: 600; }
  @media (max-width: 900px) { .guide { grid-template-columns: 1fr; gap: 0; } .guide nav.toc { display: none; } }
</style>`;

// The guide's contents list marks the section being read
const tocScript = `
  // Contents: mark the section being read
  (() => {
    const links = [...document.querySelectorAll('nav.toc a')], heads = links.map(a => document.getElementById(a.hash.slice(1)));
    const mark = () => { let i = 0; heads.forEach((h, k) => { if (h && h.getBoundingClientRect().top < 120) i = k; });
      // At the end of the page the last sections may be too short to reach the top: mark the entry that was clicked
      // if its heading is on screen, otherwise the last one
      if (innerHeight + scrollY >= document.documentElement.scrollHeight - 2) { const k = links.findIndex(a => a.hash === location.hash), r = heads[k]?.getBoundingClientRect(); i = r && r.top >= 0 && r.top < innerHeight ? k : links.length - 1; }
      links.forEach((a, k) => { a.classList.toggle('here', k === i); if (k === i) a.setAttribute('aria-current', 'location'); else a.removeAttribute('aria-current'); }); };
    addEventListener('scroll', mark, { passive: true }); addEventListener('hashchange', mark); mark(); // hashchange: a click near the end may not scroll
  })();
`;

const page = ({ dir, md, title, desc, withToc }) => {
  const ids = new Map(), toc = [];
  const slug = text => {
    const base = text.toLowerCase().trim().replace(/[^\p{L}\p{N}\s-]/gu, '').replace(/\s/g, '-');
    const n = ids.get(base) || 0; ids.set(base, n + 1);
    return n ? `${base}-${n}` : base;
  };
  const marked = new Marked({ gfm: true });
  marked.use({
    renderer: {
      // Headings get the same ids as on GitHub, so the docs' own links (#uninstalling) work
      heading({ tokens, depth }) {
        const text = this.parser.parseInline(tokens), id = slug(this.parser.parseInline(tokens, plainText)); // id from the plain text
        if (depth === 2 && id !== 'contents') toc.push({ id, text });
        return `<h${depth} id="${id}">${text}</h${depth}>\n`;
      },
    },
  });
  // Links between the docs (user-guide.md#x) become links between the pages (../guide/#x)
  let body = marked.parse(md).replace(/href="(user-guide|privacy|support)\.md(#[^"]*)?"/g,
    (m, p, hash = '') => `href="${p === dir || (p === 'user-guide' && dir === 'guide') ? '' : `../${p === 'user-guide' ? 'guide' : p}/`}${hash}"`);
  // Images point at site/images/ so they also show on GitHub; on the site that folder is the root's images/
  body = body.replace(/"\.\.\/site\/images\//g, '"../images/');
  // The guide's own Contents list is kept for phones; wide screens get the sidebar instead
  body = body.replace(/<h2 id="contents">Contents<\/h2>\s*<ol>/, '<h2 id="contents" class="inline-toc">Contents</h2>\n<ol class="inline-toc">');
  // Wi-Fi stays on one line (text only, never inside a tag)
  body = body.replace(/>[^<]+/g, text => text.replaceAll('Wi-Fi', '<span class="nowrap">Wi-Fi</span>'));
  const article = `<article class="doc" data-page="${dir}">\n${body}</article>`;
  const html = `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title}</title>
<meta name="description" content="${desc}">
<link rel="icon" type="image/svg+xml" href="../images/icon.svg">
<link rel="icon" type="image/png" sizes="32x32" href="../images/icon-32.png">
<link rel="canonical" href="${SITE}/${dir}/">
<meta property="og:type" content="article">
<meta property="og:site_name" content="UpDroid">
<meta property="og:url" content="${SITE}/${dir}/">
<meta property="og:title" content="${title}">
<meta property="og:description" content="${desc}">
${shareImage}
<meta name="twitter:card" content="summary_large_image">
${preTheme}
${style.replace('</style>', docStyle)}
</head>
<body>
${oneDown(between(site, '<header class="nav">', '</header>'), dir)}
<main id="main" class="wrap page${withToc ? ' guide' : ''}">
${withToc ? `  <nav class="toc" aria-label="Contents">
    <p>Contents</p>
    <ol>
${toc.map(t => `      <li><a href="#${t.id}">${t.text}</a></li>`).join('\n')}
    </ol>
  </nav>
` : ''}  ${article}
</main>
${oneDown(between(site, '<footer>', '</footer>'), dir)}
<script>
${theme}
${withToc ? tocScript : ''}</script>
</body>
</html>
`;
  fs.mkdirSync(path.join(out, dir), { recursive: true });
  fs.writeFileSync(path.join(out, dir, 'index.html'), html);
  console.log(`${dir}: ${ids.size} headings`);
};

const read = (folder, name) => fs.readFileSync(path.join(folder, name), 'utf8').replaceAll('\r\n', '\n'); // a Windows checkout may have CRLF
page({ dir: 'guide', md: read(guideDocs, 'user-guide.md'), title: 'UpDroid User Guide', withToc: true,
  desc: 'Install UpDroid, turn on auto-tap with Allow restricted settings, and run Check All.' });
page({ dir: 'privacy', md: read(path.join(root, 'docs'), 'privacy.md'), title: 'UpDroid Privacy Policy',
  desc: 'UpDroid collects nothing about you. It goes online only for its own new versions.' });
page({ dir: 'support', md: read(path.join(root, 'docs'), 'support.md'), title: 'UpDroid Support',
  desc: 'Get help with UpDroid, report a problem, or report a security issue.' });

// Page not found: GitHub Pages shows /404.html for any missing address, at any depth, so its links start at the root
const fromRoot = html => html
  .replace(/href="#"/g, 'href="/"')
  .replace(/href="#(?!main")([^"]+)"/g, 'href="/#$1"')
  .replace(/src="images\//g, 'src="/images/')
  .replace(/href="(guide|privacy|support)\/"/g, 'href="/$1/"');
fs.writeFileSync(path.join(out, '404.html'), `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Page not found · UpDroid</title>
<meta name="robots" content="noindex">
<link rel="icon" type="image/svg+xml" href="/images/icon.svg">
${preTheme}
${style.replace('</style>', docStyle)}
</head>
<body>
${fromRoot(between(site, '<header class="nav">', '</header>'))}
<main id="main" class="wrap page">
  <article class="doc">
<h1>Page not found</h1>
<p>There's no page at this address. It may have moved or the link may have a typo.</p>
<p><a href="/">Go to the home page</a></p>
  </article>
</main>
${fromRoot(between(site, '<footer>', '</footer>'))}
<script>
${theme}
</script>
</body>
</html>
`);
console.log('404: page not found');

// Check what was written, so a marked update or a docs edit that breaks the pages fails here, not on the live site
const problems = [];
const pages = { '': 'index.html', guide: 'guide/index.html', privacy: 'privacy/index.html', support: 'support/index.html', 404: '404.html' };
const htmlOf = file => fs.readFileSync(path.join(out, file), 'utf8');
for (const [dir, file] of Object.entries(pages)) {
  const html = htmlOf(file);
  if (dir && dir !== '404') {
    const article = between(html, '<article', '</article>');
    if (!/<h1 id=/.test(article) || !/<h2 id=/.test(article) || !/<p>/.test(article)) problems.push(`${file}: headings or paragraphs are missing`);
    if (/\]\(|\*\*|^#+ /m.test(article)) problems.push(`${file}: Markdown left as text`);
  }
  for (const [, link] of html.matchAll(/\s(?:href|src|data-light|data-dark|poster)="([^"]*)"/g)) {
    if (/^(https?:|mailto:|data:)/.test(link) || link === '#') continue;
    const url = new URL(link, `https://site/${file.replace('index.html', '')}`);
    let target = decodeURIComponent(url.pathname.slice(1));
    if (!target || target.endsWith('/')) target += 'index.html';
    // The home page's video names a base: the script adds .mp4 and the still pictures' endings
    const found = [target, `${target}.mp4`].find(t => fs.existsSync(path.join(out, t)));
    if (!found) problems.push(`${file}: ${link} doesn't exist`);
    else if (url.hash && !htmlOf(found).includes(`id="${decodeURIComponent(url.hash.slice(1))}"`)) problems.push(`${file}: ${link} has no such section`);
  }
}
if (problems.length) { console.error(problems.join('\n')); process.exit(1); }
console.log('links checked');
