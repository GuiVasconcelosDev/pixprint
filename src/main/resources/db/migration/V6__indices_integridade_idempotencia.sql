CREATE INDEX IF NOT EXISTS idx_pedidos_status_pago_em
    ON pedidos (status, pago_em);

CREATE INDEX IF NOT EXISTS idx_auditoria_alvo
    ON auditoria (alvo);

ALTER TABLE pedidos
    ADD COLUMN IF NOT EXISTS chave_idempotencia VARCHAR(100) UNIQUE,
    ADD COLUMN IF NOT EXISTS impressao_iniciada_em TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS cancelado_em TIMESTAMP WITH TIME ZONE,
    ADD COLUMN IF NOT EXISTS cancelado_por VARCHAR(100),
    ADD COLUMN IF NOT EXISTS motivo_cancelamento VARCHAR(255);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM pg_constraint
         WHERE conname = 'chk_pedidos_valor_positivo'
    ) THEN
        ALTER TABLE pedidos
            ADD CONSTRAINT chk_pedidos_valor_positivo CHECK (valor > 0);
    END IF;
END $$;