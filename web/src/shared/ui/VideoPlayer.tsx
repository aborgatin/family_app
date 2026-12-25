interface VideoPlayerProps {
  /** Where the video is read from; the browser asks for the parts it needs as it plays. */
  src: string;
  /** Already translated: what the video is of. */
  label: string;
  /** The video can't be read or played; the screen finds out why and shows that instead. */
  onError: () => void;
}

/**
 * A video, across the whole column at the top of a `Page`, or at its place in a text or a
 * `PictureStrip`, with the browser's own controls: play, seek, full screen. It keeps its shape, an upright one no taller than most of the
 * window. Nothing but its beginning is read before it is played.
 */
export function VideoPlayer({ src, label, onError }: VideoPlayerProps) {
  return (
    <video
      src={src}
      aria-label={label}
      controls
      playsInline
      preload="metadata"
      className="block max-h-[70dvh] min-h-44 w-full rounded-2xl bg-fill object-contain"
      onError={onError}
    />
  );
}
