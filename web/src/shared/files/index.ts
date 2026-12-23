// Files kept on this device: the Documents a Member has opened, and every Recipe's cover.
export { clearKeptFiles, openedDocuments, recipeCovers } from './keptFiles';

/** The largest file the server takes (a Document, a photo for a cover): 20 MB, checked here first. */
export const UPLOAD_MAX_SIZE = 20 * 1024 * 1024;
