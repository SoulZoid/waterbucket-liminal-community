import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

final class ConvertTexture {
    public static void main(String[] args) throws Exception {
        var image = ImageIO.read(Path.of(args[0]).toFile());
        if (image == null) throw new IllegalArgumentException("Unsupported embedded glTF image");
        if (args.length == 5) {
            int gutter = Integer.parseInt(args[2]);
            int wrapS = Integer.parseInt(args[3]);
            int wrapT = Integer.parseInt(args[4]);
            var padded = new BufferedImage(image.getWidth() + 2 * gutter,
                    image.getHeight() + 2 * gutter, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < padded.getHeight(); y++) {
                int sourceY = sample(y - gutter, image.getHeight(), wrapT);
                for (int x = 0; x < padded.getWidth(); x++) {
                    int sourceX = sample(x - gutter, image.getWidth(), wrapS);
                    padded.setRGB(x, y, image.getRGB(sourceX, sourceY));
                }
            }
            image = padded;
        }
        if (!ImageIO.write(image, "PNG", Path.of(args[1]).toFile())) {
            throw new IllegalArgumentException("Unsupported embedded glTF image");
        }
    }

    private static int sample(int coordinate, int size, int wrap) {
        return switch (wrap) {
            case 33071 -> Math.clamp(coordinate, 0, size - 1);
            case 10497 -> Math.floorMod(coordinate, size);
            case 33648 -> {
                int reflected = Math.floorMod(coordinate, 2 * size);
                yield reflected < size ? reflected : 2 * size - 1 - reflected;
            }
            default -> throw new IllegalArgumentException("Unsupported glTF wrap mode " + wrap);
        };
    }
}
