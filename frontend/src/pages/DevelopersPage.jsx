import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, ArrowUpRight } from 'lucide-react';
import BrandLogo from '../components/BrandLogo';
import Footer from '../components/Footer';
import { DEVELOPERS } from '../data/developers';
import { COLLEGE } from '../data/collegeInfo';

/**
 * Photos are optional: src/assets/developers/<first name>.jpg (or .png, .webp), e.g. mukesh.jpg.
 * Without one, the card shows the initials.
 */
const PHOTOS = Object.fromEntries(
  Object.entries(
    import.meta.glob('../assets/developers/*.{jpg,jpeg,png,webp}', { eager: true, query: '?url', import: 'default' })
  ).map(([path, url]) => [path.split('/').pop().split('.')[0].toLowerCase(), url])
);
const photoOf = (name) => PHOTOS[name.split(' ')[0].toLowerCase()];

/** lucide-react no longer ships brand icons. */
function LinkedInIcon({ className }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" className={className}>
      <path d="M20.45 20.45h-3.56v-5.57c0-1.33-.02-3.04-1.85-3.04-1.85 0-2.14 1.45-2.14 2.94v5.67H9.35V9h3.41v1.56h.05c.48-.9 1.64-1.85 3.37-1.85 3.6 0 4.27 2.37 4.27 5.46v6.28zM5.34 7.43a2.06 2.06 0 1 1 0-4.13 2.06 2.06 0 0 1 0 4.13zM7.12 20.45H3.56V9h3.56v11.45z" />
    </svg>
  );
}

function DeveloperCard({ name, initials, linkedin }) {
  const photo = photoOf(name);
  return (
    <a
      href={linkedin}
      target="_blank"
      rel="noopener noreferrer"
      aria-label={`${name} on LinkedIn (opens in a new tab)`}
      className="group flex h-full items-center gap-4 rounded-2xl bg-white p-4 shadow-sm ring-1 ring-slate-200 transition hover:-translate-y-1 hover:shadow-xl hover:ring-blue-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-700 motion-reduce:transform-none sm:flex-col sm:items-start sm:gap-0 sm:p-6"
    >
      <span
        aria-hidden="true"
        className="flex h-14 w-14 shrink-0 items-center justify-center overflow-hidden rounded-2xl bg-blue-900 text-lg font-bold text-amber-300 transition-colors group-hover:bg-amber-400 group-hover:text-slate-950 sm:h-20 sm:w-20 sm:text-2xl"
      >
        {photo ? <img src={photo} alt="" className="h-full w-full object-cover" /> : initials}
      </span>
      <span className="min-w-0 flex-1 sm:mt-6 sm:w-full">
        <span className="block text-lg font-bold leading-snug text-slate-900 sm:text-xl">{name}</span>
        <span className="mt-1 flex items-center gap-2 text-sm font-semibold text-blue-700 sm:mt-4">
          <LinkedInIcon className="h-4 w-4" /> LinkedIn
          <ArrowUpRight className="ml-auto h-5 w-5 text-slate-400 transition-colors group-hover:text-blue-700" aria-hidden="true" />
        </span>
      </span>
    </a>
  );
}

export default function DevelopersPage() {
  // The link here sits at the bottom of the home page, and the router keeps the scroll position.
  useEffect(() => {
    window.scrollTo(0, 0);
  }, []);

  return (
    <div className="flex min-h-screen flex-col bg-slate-50 text-slate-900">
      <header className="border-b border-gray-200 bg-white px-4 py-3 md:px-8">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-3">
          <Link to="/" className="flex min-w-0 items-center gap-3">
            <BrandLogo className="h-11 shrink-0" />
            <span className="min-w-0">
              <span className="block truncate text-[15px] font-bold leading-tight">{COLLEGE.shortName}</span>
              <span className="block truncate text-[11px] text-gray-500">Training &amp; Placement Cell</span>
            </span>
          </Link>
          <Link
            to="/"
            className="inline-flex shrink-0 items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium text-gray-600 transition-colors hover:bg-gray-100 hover:text-blue-700"
          >
            <ArrowLeft className="h-4 w-4" /> Home
          </Link>
        </div>
      </header>

      <main className="flex-1">
        <section className="relative isolate overflow-hidden bg-slate-950 px-4 pb-32 pt-16 md:px-8 md:pb-40 md:pt-24">
          <img src="/campus/campus-main-block.webp" alt="" className="absolute inset-0 -z-20 h-full w-full object-cover" />
          <div className="absolute inset-0 -z-10 bg-gradient-to-r from-slate-950/95 via-blue-950/85 to-blue-900/50" />
          <div className="mx-auto max-w-7xl">
            <h1 className="max-w-3xl text-4xl font-bold leading-[1.08] tracking-tight text-white sm:text-5xl md:text-6xl">
              Meet the developers
            </h1>
            <p className="mt-5 max-w-xl text-base leading-relaxed text-blue-100 md:text-lg">
              The team that came together to build the {COLLEGE.shortName} placement website and mobile app.
              Choose a name to connect on LinkedIn.
            </p>
          </div>
        </section>

        <section aria-label="Developers" className="relative z-10 -mt-20 px-4 pb-20 md:-mt-24 md:px-8">
          <ul className="mx-auto grid max-w-7xl gap-3 sm:grid-cols-2 sm:gap-5 lg:grid-cols-3">
            {DEVELOPERS.map((dev) => (
              <li key={dev.linkedin}>
                <DeveloperCard {...dev} />
              </li>
            ))}
          </ul>
        </section>
      </main>
      <Footer />
    </div>
  );
}
