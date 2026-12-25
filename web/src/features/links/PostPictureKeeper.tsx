import { useEffect } from 'react';
import { keepOnlyPictures } from './postPictures';
import { useKeptPictureIds } from './useKeptPage';

/**
 * Drops the pictures of Kept pages kept on this device that no Kept page the Member sees names any
 * more, whatever screen is open. Shows nothing; mount it once, for the whole app. Before a pull has
 * brought the Kept pages nothing is dropped.
 */
export function PostPictureKeeper() {
  const pictureIds = useKeptPictureIds();
  useEffect(() => {
    if (pictureIds !== undefined) void keepOnlyPictures(pictureIds);
  }, [pictureIds]);
  return null;
}
