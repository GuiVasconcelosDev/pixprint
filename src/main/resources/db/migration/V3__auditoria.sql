CREATE TABLE IF NOT EXISTS auditoria (
    id UUID PRIMARY KEY,
    ocorrido_em TIMESTAMP WITH TIME ZONE NOT NULL,
    usuario VARCHAR(100),
    acao VARCHAR(40) NOT NULL,
    alvo VARCHAR(120),
    detalhe VARCHAR(255),
    ip VARCHAR(64)
);

CREATE INDEX IF NOT EXISTS idx_auditoria_ocorrido_em ON auditoria (ocorrido_em);
CREATE INDEX IF NOT EXISTS idx_auditoria_acao ON auditoria (acao);