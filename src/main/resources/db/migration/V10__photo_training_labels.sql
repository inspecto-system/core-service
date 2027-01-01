-- Opt-in is part of the attached photo so deleting the photo or its observation deletes it too.
ALTER TABLE observation_photos
    ADD COLUMN training_category_id uuid,
    ADD COLUMN training_confirmed_at timestamptz,
    ADD CONSTRAINT observation_photos_training_label_ck
        CHECK ((training_category_id IS NULL) = (training_confirmed_at IS NULL));
