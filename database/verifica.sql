-- Controlli di sola lettura dopo l'importazione.
SELECT 'ruoli' AS tabella, count(*) AS righe FROM ruoli
UNION ALL SELECT 'utenti', count(*) FROM utenti
UNION ALL SELECT 'ristoranti', count(*) FROM ristoranti
UNION ALL SELECT 'gestione_ristoranti', count(*) FROM gestione_ristoranti
UNION ALL SELECT 'recensioni', count(*) FROM recensioni
UNION ALL SELECT 'preferiti', count(*) FROM preferiti;

SELECT count(*) AS ristoranti_con_prezzo_euro FROM ristoranti WHERE prezzo_medio IS NOT NULL;
SELECT count(*) AS recensioni_con_risposta FROM recensioni WHERE risposta_ristoratore IS NOT NULL;

-- Deve essere zero: un gestore associato a un locale deve avere ruolo ristoratore.
SELECT count(*) AS gestori_con_ruolo_errato
FROM gestione_ristoranti g
JOIN utenti u ON u.id_utente = g.id_gestore
JOIN ruoli r ON r.id_ruolo = u.id_ruolo
WHERE r.nome_ruolo <> 'ristoratore';
