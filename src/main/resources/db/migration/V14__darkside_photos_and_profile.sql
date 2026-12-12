-- Photos and taste scales (0 to 5, like the catalogue's) for the Darkside flavours added by hand in V11.
-- The shop the catalogue comes from does not sell Darkside, so the photos are links to US shops' pictures:
-- hookahvault.com, and iconhookah.com for Mintslide. US packs name Supernova "Ultranova" and Space Ichi
-- "Space Lychee"; no shop has a photo of Xperience Needls, so it shows the Core Needls pack.
-- The scales are an estimate from the flavour notes.
UPDATE tobacco t SET image_url = v.image_url, sweetness = v.sweetness, sourness = v.sourness,
                     spiciness = v.spiciness, freshness = v.freshness
FROM (VALUES
    ('Darkside Bananapapa (Бананапапа)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Bananapapa.png?v=1778719633&width=400', 4, 0, 0, 0),
    ('Darkside Supernova (Супернова)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Supernova_png.png?v=1790110262&width=400', 0, 0, 0, 5),
    ('Darkside Falling Star (Фоллінг Стар)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Falling_Star.png?v=1778732836&width=400', 4, 2, 0, 0),
    ('Darkside Needls (Нідлс)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Needls.png?v=1778776759&width=400', 1, 0, 2, 3),
    ('Darkside Gyawa Rebel (Гуава Ребел)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Darkside_Gyawa_Rebel.png?v=1778733630&width=400', 3, 2, 0, 0),
    ('Darkside Xperience Needls (Нідлс)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Needls.png?v=1778776759&width=400', 1, 0, 2, 3),
    ('Darkside Xperience Space Ichi (Спейс Ічі)',
     'https://cdn.shopify.com/s/files/1/0603/4056/8199/files/Darkside_Tobacco_Space_Lychee.png?v=1778734182&width=400', 4, 1, 0, 0),
    ('Darkside Xperience Mintslide (Мінтслайд)',
     'https://cdn.shopify.com/s/files/1/0082/3502/4466/files/DarksideXperienceMintslideHookahShishaFlavor.webp?v=1794107855&width=400', 1, 0, 0, 5)
) AS v(name, image_url, sweetness, sourness, spiciness, freshness)
WHERE t.name = v.name AND t.image_url IS NULL;
