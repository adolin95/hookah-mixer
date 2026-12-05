-- The same expression as the generated column tobacco.flavour_key (V2), so that a name can be looked up
-- before it is written: the Ukrainian name of a flavour may already belong to a row read from another pack.
CREATE FUNCTION flavour_key_of(name TEXT) RETURNS TEXT
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
    RETURN regexp_replace(
        translate(
            lower(CASE
                WHEN regexp_replace(name, '\s*\([^)]*\)', '', 'g') ~* '(soft|medium|strong|light|hard|line)\s*$' THEN name
                ELSE regexp_replace(name, '\s*\([^)]*\)', '', 'g')
            END),
            'асеорхукмтвнёі', 'aceopxykmtbhei'),
        '[[:space:][:punct:]]', '', 'g');
