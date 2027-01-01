ALTER TABLE defect_observations
    ADD COLUMN repair_plan jsonb,
    ADD CONSTRAINT observation_repair_plan_object
        CHECK (repair_plan IS NULL OR jsonb_typeof(repair_plan) = 'object');
