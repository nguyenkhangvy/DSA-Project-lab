package medicare.store;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.util.Properties;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import medicare.reception.Reception;

/** One writer, one versioned checkpoint and its append-only human-readable activity log. */
public final class Database implements AutoCloseable {
    private final Connection db;
    private long revision;
    private int savedEvents;

    public Database(Path config) throws IOException, SQLException {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(config)) { p.load(in); }
        db = DriverManager.getConnection(p.getProperty("url"), p.getProperty("user"), p.getProperty("password"));
        try (Statement st = db.createStatement()) {
            for (String query : Files.readString(Path.of("sql/schema.sql")).split(";"))
                if (!query.isBlank()) st.execute(query);
        } catch (SQLException e) {
            db.close();
            throw e;
        }
    }

    private static byte[] hash(char[] password, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600000, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    public boolean setupRequired() throws SQLException {
        try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM staff")) {
            r.next();
            return r.getInt(1) == 0;
        }
    }
    public void setup(char[][] passwords) throws Exception {
        if (!setupRequired()) throw new SQLException("Accounts already exist.");
        SecureRandom rng = new SecureRandom();
        db.setAutoCommit(false);
        try (var insert = db.prepareStatement("INSERT INTO staff VALUES (?,?,?)")) {
            for (int i = 0; i < 5; i++) {
                byte[] salt = new byte[16];
                rng.nextBytes(salt);
                if (passwords[i].length < 6) throw new IllegalArgumentException("Use at least 6 characters per password.");
                insert.setInt(1, i + 1);
                insert.setBytes(2, salt);
                insert.setBytes(3, hash(passwords[i], salt));
                insert.executeUpdate();
            }
            db.commit();
        } catch (Exception e) { db.rollback(); throw e; }
        finally { db.setAutoCommit(true); }
    }
    public boolean authenticate(int hospital, char[] password) throws Exception {
        try (var st = db.prepareStatement("SELECT salt,password_hash FROM staff WHERE hospital_id=?")) {
            st.setInt(1, hospital);
            try (var rs = st.executeQuery()) {
                return rs.next() && MessageDigest.isEqual(rs.getBytes(2), hash(password,rs.getBytes(1)));
            }
        }
    }

    public byte[] load() throws SQLException {
        try (Statement s = db.createStatement();
             ResultSet r = s.executeQuery("SELECT revision,payload,(SELECT COUNT(*) FROM activity) FROM app_checkpoint WHERE id=1")) {
            if (!r.next()) return null;
            revision = r.getLong(1);
            savedEvents = r.getInt(3);
            return r.getBytes(2);
        }
    }

    public void commit(byte[] snapshot, Reception reception) throws SQLException {
        String query = revision == 0 ? "INSERT INTO app_checkpoint(payload,id,revision) VALUES (?,1,1)"
                : "UPDATE app_checkpoint SET payload=?, revision=revision+1 WHERE id=1 AND revision=?";
        db.setAutoCommit(false);
        try (var state = db.prepareStatement(query);
             var log = db.prepareStatement("INSERT INTO activity VALUES (?,?,?,?,?)")) {
            state.setBytes(1, snapshot);
            if (revision > 0) state.setLong(2, revision);
            if (state.executeUpdate() != 1) throw new SQLException("Another session saved changes. Reopen the application.");
            for (int i = savedEvents; i < reception.eventCount(); i++) {
                var e = reception.event(i);
                log.setInt(1, i + 1); log.setInt(2, e.hospital());
                if (e.visitId() == 0) log.setNull(3, Types.INTEGER);
                else log.setInt(3, e.visitId());
                log.setObject(4, e.at()); log.setString(5, e.detail()); log.addBatch();
            }
            log.executeBatch();
            db.commit();
            revision++;
            savedEvents = reception.eventCount();
        } catch (SQLException e) { db.rollback(); throw e; }
        finally { db.setAutoCommit(true); }
    }

    @Override public void close() throws SQLException { db.close(); }
}
