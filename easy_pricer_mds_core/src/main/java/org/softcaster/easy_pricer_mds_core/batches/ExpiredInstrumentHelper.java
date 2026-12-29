package org.softcaster.easy_pricer_mds_core.batches;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Cancella quotazioni e anagrafica degli strumenti scaduti eseguendo
 * ddl/purge_expired_instruments.sql: le regole stanno solo nello script, qui si
 * legge l'elenco che prepara e si conferma o annulla la transazione.
 */
@Service("expiredInstrumentHelper")
public class ExpiredInstrumentHelper {

    private static final String SCRIPT = "/sql/purge_expired_instruments.sql";

    @Autowired
    private DataSource dataSource;

    /**
     * Strumento scaduto.
     *
     * @param quotes numero di quotazioni
     * @param keepReason perche' resta, null se va cancellato
     */
    public record ExpiredInstrument(Integer id, String assetClass, String code, String description, LocalDate maturityDate,
            int quotes, String keepReason) {

        public boolean toDelete() {
            return keepReason == null;
        }
    }

    /**
     * Prova la cancellazione e la annulla.
     *
     * @return gli strumenti scaduti, prima quelli da cancellare
     */
    public List<ExpiredInstrument> preview() {
        return run(null);
    }

    /**
     * Cancella gli strumenti confermati dall'utente. Se nel frattempo l'elenco e'
     * cambiato (es. una nuova transazione) non cancella nulla.
     *
     * @param confirmed elenco restituito da {@link #preview()}
     * @return gli strumenti cancellati
     */
    public List<ExpiredInstrument> purge(List<ExpiredInstrument> confirmed) {
        return run(toDelete(confirmed));
    }

    public static List<ExpiredInstrument> toDelete(List<ExpiredInstrument> instruments) {
        return instruments.stream().filter(ExpiredInstrument::toDelete).toList();
    }

    private List<ExpiredInstrument> run(List<ExpiredInstrument> confirmed) {
        try (Connection connection = dataSource.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                // valgono solo per questa transazione: la conferma o l'annullamento e' deciso qui
                statement.execute("SET LOCAL purge.dry_run = 'false'");
                statement.execute("SET LOCAL lock_timeout = '10s'");
                statement.execute(script());
                List<ExpiredInstrument> expired = read(statement);
                if (confirmed == null) {
                    return expired;
                }
                List<ExpiredInstrument> deleted = toDelete(expired);
                if (!deleted.equals(confirmed)) {
                    throw new IllegalStateException("The list of expired instruments has changed: nothing deleted, refresh and check it again");
                }
                connection.commit();
                return deleted;
            } finally {
                // senza effetto dopo il commit
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Nothing deleted: " + e.getMessage(), e);
        }
    }

    private static List<ExpiredInstrument> read(Statement statement) throws SQLException {
        List<ExpiredInstrument> expired = new ArrayList<>();
        try (ResultSet rs = statement.executeQuery("SELECT id_master_data, asset_class, code, description, maturity_date, quotes, keep_reason"
                + " FROM tmp_expired ORDER BY keep_reason IS NOT NULL, asset_class, maturity_date, code")) {
            while (rs.next()) {
                expired.add(new ExpiredInstrument(rs.getInt("id_master_data"), rs.getString("asset_class"), rs.getString("code"),
                        rs.getString("description"), rs.getObject("maturity_date", LocalDate.class), rs.getInt("quotes"),
                        rs.getString("keep_reason")));
            }
        }
        return expired;
    }

    private static String script() {
        try (InputStream in = ExpiredInstrumentHelper.class.getResourceAsStream(SCRIPT)) {
            if (in == null) {
                throw new IllegalStateException("Script not found: " + SCRIPT);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + SCRIPT + ": " + e.getMessage(), e);
        }
    }
}