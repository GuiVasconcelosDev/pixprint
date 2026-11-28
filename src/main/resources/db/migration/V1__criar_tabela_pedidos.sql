CREATE TABLE IF NOT EXISTS pedidos (
    id UUID PRIMARY KEY,
    valor NUMERIC(12, 2) NOT NULL,
    txid VARCHAR(100) UNIQUE,
    end_to_end_id VARCHAR(100) UNIQUE,
    status VARCHAR(30) NOT NULL,
    criado_em TIMESTAMP WITH TIME ZONE NOT NULL,
    pago_em TIMESTAMP WITH TIME ZONE,
    impresso_em TIMESTAMP WITH TIME ZONE,
    retirado_em TIMESTAMP WITH TIME ZONE,
    reimpresso_em TIMESTAMP WITH TIME ZONE,
    reimpresso_por VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_pedidos_pago_em ON pedidos (pago_em);
CREATE INDEX IF NOT EXISTS idx_pedidos_status ON pedidos (status);