-- Eseguire con psql collegato al database amministrativo postgres.
-- La quotatura preserva esattamente dbTK, come richiesto dalla connessione JDBC.
\set ON_ERROR_STOP on
\if :{?nome_db}
\else
  \set nome_db dbTK
\endif
CREATE DATABASE :"nome_db" WITH TEMPLATE template0 ENCODING 'UTF8';
