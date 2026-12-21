package medicare.resources;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;

/** Giường trống lâu nhất được cấp trước. Thứ tự này phải còn sau khi lưu, và bản lưu cũ vẫn mở được. */
public final class FreeBedTest {
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 21, 8, 0);

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static byte[] save(ResourceService s) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        s.writeTo(new DataOutputStream(bytes));
        return bytes.toByteArray();
    }

    private static ResourceService load(byte[] data) throws IOException {
        ResourceService s = new ResourceService();
        s.readFrom(new DataInputStream(new ByteArrayInputStream(data)));
        return s;
    }

    public static void main(String[] args) throws IOException {
        ResourceService s = new ResourceService();
        check(s.admit(1, 1, 3, 1, T0) == 1 && s.admit(1, 2, 3, 9, T0) == 2, "first beds in number order");
        s.advanceTo(T0.plusDays(1));
        check(s.freeBeds(1) == 29, "bed 1 is free again");

        ResourceService copy = load(save(s));
        // Giường 1 vừa được trả nên đứng sau giường 3 đến 30.
        for (int i = 0; i < 28; i++) {
            check(s.admit(1, 10 + i, 3, 5, T0.plusDays(1)) == 3 + i, "longest empty bed first");
            check(copy.admit(1, 10 + i, 3, 5, T0.plusDays(1)) == 3 + i, "order survives a reload");
        }
        check(s.admit(1, 90, 3, 5, T0.plusDays(1)) == 1 && s.freeBeds(1) == 0, "returned bed comes last");
        check(s.admit(1, 91, 3, 5, T0.plusDays(1)) == 0, "then patients wait");

        // Bản 1 không có phần giường trống ở cuối. Dựng lại bằng cách cắt 5 bộ đếm và 150 mã giường.
        ResourceService before = new ResourceService();
        before.admit(2, 1, 3, 1, T0);
        before.advanceTo(T0.plusDays(1));
        byte[] now = save(before);
        byte[] old = new byte[now.length - 4 * (5 + 5 * ResourceService.BEDS)];
        for (int i = 0; i < old.length; i++) old[i] = now[i];
        old[3] = 1;
        ResourceService legacy = load(old);
        check(legacy.freeBeds(2) == 30 && legacy.admit(2, 5, 3, 1, T0.plusDays(1)) == 1, "version 1 loads by bed number");

        // Ghi trùng một giường trống phải bị từ chối thay vì cấp một giường cho hai người.
        byte[] damaged = save(before);
        damaged[damaged.length - 1] = damaged[damaged.length - 5];
        boolean rejected = false;
        try {
            load(damaged);
        } catch (IOException expected) {
            rejected = true;
        }
        check(rejected, "duplicate free bed rejected");
        System.out.println("FreeBedTest OK");
    }
}
