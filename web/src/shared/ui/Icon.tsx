import {
  Baby,
  Banknote,
  Bell,
  Book,
  Bookmark,
  Briefcase,
  Cake,
  Calendar,
  Car,
  Coffee,
  Dices,
  Dumbbell,
  Flower2,
  GraduationCap,
  Heart,
  HeartPulse,
  ChefHat,
  Link2,
  Target,
  Lightbulb,
  Luggage,
  Mountain,
  Music,
  PawPrint,
  Pill,
  Plane,
  Play,
  Shirt,
  Star,
  ToyBrick,
  TreePine,
  Wrench,
  ArrowUp,
  Check,
  ChevronDown,
  ChevronLeft,
  CircleArrowDown,
  CircleX,
  Ellipsis,
  FileText,
  ChevronRight,
  Gift,
  Globe,
  GlobeOff,
  House,
  List,
  ListChecks,
  Lock,
  LoaderCircle,
  Menu,
  Minus,
  Paperclip,
  Plus,
  Search,
  Settings,
  ShoppingCart,
  TextAlignStart,
  // eslint-disable-next-line no-restricted-syntax -- lucide's name for its two-people icon (N1 is about our names)
  Users,
  Video,
  type LucideIcon,
  Sparkles,
  SunMoon,
} from 'lucide-react';

/**
 * The app's icons, by name. Features use only these names; `lucide-react` is imported nowhere
 * else (ADR-0008: SF Symbols may not be used on the web). A new icon is added here first.
 */
const ICONS = {
  add: Plus,
  baby: Baby,
  bell: Bell,
  back: ChevronLeft,
  book: Book,
  bookmark: Bookmark,
  cake: Cake,
  calendar: Calendar,
  car: Car,
  chefHat: ChefHat,
  cart: ShoppingCart,
  check: Check,
  chevron: ChevronRight,
  clear: CircleX,
  clothes: Shirt,
  coffee: Coffee,
  description: TextAlignStart,
  dice: Dices,
  expand: ChevronDown,
  file: FileText,
  flower: Flower2,
  gift: Gift,
  heart: Heart,
  heartPulse: HeartPulse,
  home: House,
  lightbulb: Lightbulb,
  link: Link2,
  listChecks: ListChecks,
  lists: List,
  luggage: Luggage,
  minus: Minus,
  money: Banknote,
  more: Ellipsis,
  mountain: Mountain,
  music: Music,
  offline: GlobeOff,
  onDevice: CircleArrowDown,
  paperclip: Paperclip,
  paw: PawPrint,
  pill: Pill,
  private: Lock,
  plane: Plane,
  play: Play,
  reorder: Menu,
  search: Search,
  send: ArrowUp,
  settings: Settings,
  // eslint-disable-next-line no-restricted-syntax -- lucide's two-people icon, as imported above
  shared: Users,
  sparkles: Sparkles,
  spinner: LoaderCircle,
  sport: Dumbbell,
  star: Star,
  study: GraduationCap,
  sunMoon: SunMoon,
  target: Target,
  tools: Wrench,
  toy: ToyBrick,
  tree: TreePine,
  video: Video,
  web: Globe,
  work: Briefcase,
} satisfies Record<string, LucideIcon>;

export type IconName = keyof typeof ICONS;

interface IconProps {
  name: IconName;
  /** Pixel size of the square; defaults to 22, the nav bar icon size. */
  size?: number;
  /**
   * Already translated name for an icon that means something on its own. Without it the icon is
   * decoration (`aria-hidden`) and whatever contains it carries the name.
   */
  label?: string;
  /** In the secondary text colour instead of the current one. */
  secondary?: boolean;
}

/** A line icon in the current text colour. */
export function Icon({ name, size = 22, label, secondary = false }: IconProps) {
  const Glyph = ICONS[name];
  const className = secondary ? 'shrink-0 text-secondary-label' : 'shrink-0';
  return label === undefined ? (
    <Glyph size={size} strokeWidth={2} aria-hidden="true" focusable="false" className={className} />
  ) : (
    <Glyph size={size} strokeWidth={2} role="img" aria-label={label} className={className} />
  );
}
