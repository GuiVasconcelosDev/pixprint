CREATE TABLE IF NOT EXISTS usuarios_caixa (
    id UUID PRIMARY KEY,
    usuario VARCHAR(100) NOT NULL UNIQUE,
    senha_hash VARCHAR(100) NOT NULL,
    perfil VARCHAR(20) NOT NULL,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    criado_em TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_usuarios_caixa_perfil CHECK (perfil IN ('OPERADOR', 'DONO'))
);

CREATE INDEX IF NOT EXISTS idx_usuarios_caixa_perfil_ativo
    ON usuarios_caixa (perfil, ativo);