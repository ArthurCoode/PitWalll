-- No máximo um import ativo por sessão. Dois imports da mesma sessão em paralelo gastariam
-- o rate limit em dobro sem ganho nenhum (os dados são os mesmos).
CREATE UNIQUE INDEX uq_import_jobs_active_session
    ON import_jobs (session_key)
    WHERE status IN ('PENDING', 'RUNNING');

-- A OpenF1 separa o tempo total no pit lane (pit_duration) do tempo parado (stop_duration).
ALTER TABLE pit_stops ADD COLUMN stop_duration NUMERIC(6, 3);
