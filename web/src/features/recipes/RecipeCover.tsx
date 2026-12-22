import { CoverPicture, DefaultCover } from '@/shared/ui';
import { useCoverPicture } from './coverPictures';
import type { Recipe } from './useRecipes';

/** The picture of a Recipe: its cover, or the default one without a cover kept on this device. */
export function RecipeCover({ recipe }: { recipe: Recipe }) {
  const picture = useCoverPicture(recipe.coverId);
  return <CoverPicture src={picture} fallback={<DefaultCover seed={recipe.id} />} />;
}
