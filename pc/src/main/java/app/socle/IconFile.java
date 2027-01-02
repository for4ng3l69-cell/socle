package app.socle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Écrit l'icône de Socle.exe, à la fabrication. */
final class IconFile {
    public static void main(String[] a) throws IOException {
        int[] sizes = {16, 20, 24, 32, 40, 48, 64, 128, 256};
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        ByteBuffer head = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        head.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        for (int s : sizes) {
            int at = head.capacity() + body.size();
            ImageIO.write(Pc.icon(s), "png", body);
            head.put((byte) s).put((byte) s).putShort((short) 0).putShort((short) 1).putShort((short) 32)
                    .putInt(head.capacity() + body.size() - at).putInt(at);
        }
        body.writeTo(Files.newOutputStream(Files.write(Path.of(a[0]), head.array()), java.nio.file.StandardOpenOption.APPEND));
    }
}
