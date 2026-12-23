-- Versão gravada no JWT: mudar a conta soma 1 e invalida os tokens já emitidos.
ALTER TABLE users ADD COLUMN token_version INT NOT NULL DEFAULT 0;
