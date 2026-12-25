// Files kept on this device: the Documents a Member has opened, every Recipe's cover, the
// pictures of posts a Member has seen, and the videos they saved here.
export {
  clearKeptFiles,
  deviceVideos,
  onKeptFilesCleared,
  openedDocuments,
  postPictures,
  recipeCovers,
} from './keptFiles';
export {
  completeVideos,
  DEVICE_VIDEOS,
  deviceVideoUrl,
  missingPieces,
  pieceAt,
  pieceUrl,
  readRange,
  videoAtPath,
} from './videoPieces';

/** The largest file the server takes (a Document, a photo for a cover): 20 MB, checked here first. */
export const UPLOAD_MAX_SIZE = 20 * 1024 * 1024;
