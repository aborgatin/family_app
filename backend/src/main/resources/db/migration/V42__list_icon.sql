-- A List icon (spec #13 "List icon on list", ticket #212): the picture and the colour a Member
-- chose for a List, codes from the fixed sets in lists.list.ListIcons (and the web app's
-- listIconSets.ts). NULL means the List kind's icon; existing Lists keep NULL.
ALTER TABLE list ADD COLUMN icon TEXT;
ALTER TABLE list ADD COLUMN icon_color TEXT;
