/** A small original line-art firework, built in the app's coral and warm gold
 * palette. Deliberately static: no confetti, flashing or ambient animation. */
export function NewYearMark({ className }: { className?: string }) {
  return (
    <svg className={className} viewBox="0 0 48 48" fill="none" aria-hidden="true" focusable="false">
      <path d="M24 9v8m0 14v8M9 24h8m14 0h8M13.4 13.4l5.2 5.2m10.8 10.8 5.2 5.2m0-21.2-5.2 5.2M18.6 29.4l-5.2 5.2" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round"/>
      <path d="M24 17.5c0 3.6 2.9 6.5 6.5 6.5-3.6 0-6.5 2.9-6.5 6.5 0-3.6-2.9-6.5-6.5-6.5 3.6 0 6.5-2.9 6.5-6.5Z" fill="currentColor"/>
      <circle cx="24" cy="4" r="1.6" fill="currentColor"/>
      <circle cx="44" cy="24" r="1.6" fill="currentColor"/>
      <circle cx="24" cy="44" r="1.6" fill="currentColor"/>
      <circle cx="4" cy="24" r="1.6" fill="currentColor"/>
      <path d="m40 6 .7 2.3L43 9l-2.3.7L40 12l-.7-2.3L37 9l2.3-.7L40 6ZM8 36l.7 2.3 2.3.7-2.3.7L8 42l-.7-2.3L5 39l2.3-.7L8 36Z" fill="currentColor" opacity=".55"/>
    </svg>
  );
}
