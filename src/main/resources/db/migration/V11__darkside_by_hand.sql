-- Darkside is not sold at aladinkyiv.com, so these flavours are added by hand. A catalogue sync never
-- touches them: they have no page in the shop's sitemap. Notes come from shop descriptions on smokedex.info;
-- Mintslide's are guessed from its name. Already present rows (same flavour key) are left as they are.
INSERT INTO tobacco (name, brand, source_url, notes, freshness, strength, description)
VALUES
    ('Darkside Bananapapa (Бананапапа)', 'Darkside', 'https://smokedex.info/en/darkside-bnpapa-core-line',
     'Банан, Вершки', NULL, 'Міцний', 'Стиглий вершковий банан. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Supernova (Супернова)', 'Darkside', 'https://smokedex.info/en/darkside-supernova-core-line',
     'Холодок, Ментол', 5, 'Міцний', 'Дуже сильний холодок. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Falling Star (Фоллінг Стар)', 'Darkside', 'https://smokedex.info/en/darkside-falling-star-core-line',
     'Манго, Маракуйя', NULL, 'Міцний', 'Соковите манго й кислувата маракуйя. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Needls (Нідлс)', 'Darkside', 'https://smokedex.info/en/darkside-needls-core-line',
     'Хвоя, Ялина', NULL, 'Міцний', 'Хвоя: ялина, сосна. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Gyawa Rebel (Гуава Ребел)', 'Darkside', 'https://smokedex.info/en/darkside-gyawa-rebel-core-line',
     'Гуава', NULL, 'Міцний', 'Стигла кисло-солодка гуава. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Xperience Needls (Нідлс)', 'Darkside', 'https://smokedex.info/en/shisha/brand/darkside',
     'Хвоя, Ялина', NULL, 'Міцний', 'Хвоя, лінійка Xperience. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Xperience Space Ichi (Спейс Ічі)', 'Darkside', 'https://smokedex.info/en/darkside-space-ichi-core-line',
     'Лічі', NULL, 'Міцний', 'Лічі, лінійка Xperience. Додано вручну: в aladinkyiv.com немає.'),
    ('Darkside Xperience Mintslide (Мінтслайд)', 'Darkside', 'https://smokedex.info/en/shisha/brand/darkside',
     'М''ята', 4, 'Міцний', 'Ноти за назвою, не перевірено. Лінійка Xperience. Додано вручну: в aladinkyiv.com немає.')
ON CONFLICT (flavour_key) DO NOTHING;
