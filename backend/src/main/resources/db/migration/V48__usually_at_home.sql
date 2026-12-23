-- «Обычно есть дома» (spec #218, ticket #255): which Ingredient names the Family seldom has to buy,
-- so «В покупки» leaves them out unless a Member ticks them. One row per name, for every Shopping
-- list; no row: it is bought. at_home FALSE: a Member took it out, a Default perhaps.
--
-- Syncable (S1), pulled and changed by every Member; never deleted, only set again. The id is the
-- UUID v5 of name in a fixed namespace (recipes.UsuallyAtHome), so two devices teaching it one name
-- offline write one row.
CREATE TABLE usually_at_home (
  id         UUID PRIMARY KEY,
  -- The name's key (lists.ItemNames): lower case, е for ё, no spaces around.
  name       TEXT NOT NULL UNIQUE,
  at_home    BOOLEAN NOT NULL,
  version    BIGINT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL,
  deleted    BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TRIGGER usually_at_home_bump_version
  BEFORE INSERT OR UPDATE ON usually_at_home
  FOR EACH ROW EXECUTE FUNCTION bump_version();

-- Defaults, for a running installation and a new one alike. Names match whole, so the usual ways to
-- write one thing are each a row.
INSERT INTO usually_at_home (id, name, at_home) VALUES
  -- Salt, sugar, water.
  ('a2a84f76-d093-5b3f-8e5a-971fa1316e33', 'соль', TRUE),
  ('a90d7e80-c520-50a6-baec-860ce39183b4', 'морская соль', TRUE),
  ('89038abe-ceae-5d18-b2cb-7b01d93dac00', 'сахар', TRUE),
  ('b4ef5b03-e850-5b55-bb79-dc353de931bb', 'вода', TRUE),
  -- Pepper.
  ('adfc46f2-eadf-5e91-b4aa-425e6fc95a7a', 'перец', TRUE),
  ('12a43b15-88cb-5efa-addd-e02d15c79843', 'черный перец', TRUE),
  ('28fbfa0f-7351-552e-ad79-89afd90b0ba8', 'перец черный', TRUE),
  ('ddfcc805-7b78-50da-bc26-f015ba495d62', 'молотый перец', TRUE),
  ('f74401f2-ccef-59d0-b8e8-39b3d02398b4', 'черный молотый перец', TRUE),
  ('2565e8f3-b344-5a29-8394-01be948020e9', 'молотый черный перец', TRUE),
  ('ce96bdc8-fdc1-53ef-b512-12932dc2164e', 'перец горошком', TRUE),
  ('7b2e258e-7f8f-54e9-a3ab-b15f96d66dd5', 'черный перец горошком', TRUE),
  ('df6cb9c2-e918-5f22-af61-300a4372ae03', 'красный молотый перец', TRUE),
  -- Oil (not butter, «сливочное масло»).
  ('21c69af3-726f-597d-ad03-830c0919350e', 'масло', TRUE),
  ('619f13c7-4fd1-591c-be07-b6bb6d728745', 'растительное масло', TRUE),
  ('bbc2a359-ccdc-592b-9839-3e0b43d82354', 'масло растительное', TRUE),
  ('0af14b3b-1da7-56a9-a7c5-dbfb4ba59bb7', 'подсолнечное масло', TRUE),
  ('dc66ad06-aabe-5b17-9144-f9cc35950490', 'масло подсолнечное', TRUE),
  ('5b0cfab3-8831-5a30-a2e5-9324fe3a1d4e', 'оливковое масло', TRUE),
  ('acd4c629-9542-5eb8-b183-41361a48c1db', 'масло оливковое', TRUE),
  -- Common spices.
  ('49329a3b-5a97-5ea8-bfcb-9b40d320e8d6', 'специи', TRUE),
  ('694054b8-a67b-5569-b8f7-41ce76e5fd13', 'лавровый лист', TRUE),
  ('0675d500-b85a-5b06-ad49-a3b0102d48e9', 'паприка', TRUE),
  ('48f24a20-1d5c-57f9-b377-81b868b044b4', 'куркума', TRUE),
  ('1716a13f-74eb-56ea-8cf0-784185a2c6cd', 'корица', TRUE),
  ('75d8382b-d294-5191-808d-065298759274', 'кориандр', TRUE),
  ('8bd07716-c3b7-5d45-afbf-51b0a9a56a4e', 'зира', TRUE),
  ('05a39093-0fd4-5d8d-aaac-3b120e176b08', 'орегано', TRUE),
  ('749500b6-7978-5aaf-ac87-1079ccc78440', 'карри', TRUE),
  ('92f946be-f43b-5700-ac3b-3c585af3790f', 'гвоздика', TRUE),
  ('51572030-d16c-567c-96a4-16720bdac558', 'мускатный орех', TRUE),
  ('df5faff8-fe68-516d-8bef-5caf47536a7d', 'хмели-сунели', TRUE),
  ('5d365ff4-14d1-5b1e-8714-43d15a7aaaf2', 'ванилин', TRUE),
  ('c52779ff-e11a-51a4-860c-2dac83b83f22', 'ванильный сахар', TRUE);
