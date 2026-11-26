package github.daniellaur.dmgplus.client.microgame;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Tiny particle system. Particles are either flat colored squares or, like the game's block
 * break particles, small chunks cut out of a 16x16 texture. Purely cosmetic.
 */
public final class Particles {

    private static final class Particle {
        float x, y, prevX, prevY, vx, vy, size;
        int age, life, color;
        String texture;
        int u, v;
    }

    private final List<Particle> particles = new ArrayList<>();
    // Cosmetic only, so it doesn't need the shared round seed.
    private final Random random = new Random();
    private final float gravity;

    public Particles(float gravity) {
        this.gravity = gravity;
    }

    public void burst(float x, float y, int count, float speed, int[] colors, float size, int life) {
        for (int i = 0; i < count; i++) {
            Particle pt = spawn(x, y, speed, size, life);
            pt.color = colors[random.nextInt(colors.length)];
        }
    }

    /** Chunks of a 16x16 texture (e.g. "block/stone"), like breaking a block. */
    public void burstTexture(float x, float y, int count, float speed, String texture, float size, int life) {
        for (int i = 0; i < count; i++) {
            Particle pt = spawn(x, y, speed, size, life);
            pt.texture = texture;
            pt.u = random.nextInt(13);
            pt.v = random.nextInt(13);
            pt.color = Draw.WHITE;
        }
    }

    /** Chunks spread over a whole block-sized area, flying outwards. */
    public void breakBlock(float x, float y, float size, String texture, int count) {
        for (int i = 0; i < count; i++) {
            float px = x + random.nextFloat() * size;
            float py = y + random.nextFloat() * size;
            Particle pt = spawn(px, py, size * 0.12f, size * 0.16f, 16);
            float dx = px - (x + size / 2);
            float dy = py - (y + size / 2);
            pt.vx = dx * 0.12f + (random.nextFloat() - 0.5f);
            pt.vy = dy * 0.12f - size * 0.06f;
            pt.texture = texture;
            pt.u = random.nextInt(13);
            pt.v = random.nextInt(13);
            pt.color = Draw.WHITE;
        }
    }

    private Particle spawn(float x, float y, float speed, float size, int life) {
        Particle pt = new Particle();
        double angle = random.nextDouble() * Math.PI * 2;
        float v = speed * (0.4f + random.nextFloat() * 0.6f);
        pt.x = pt.prevX = x;
        pt.y = pt.prevY = y;
        pt.vx = (float) Math.cos(angle) * v;
        pt.vy = (float) Math.sin(angle) * v - speed * 0.3f;
        pt.size = size * (0.6f + random.nextFloat() * 0.8f);
        pt.life = life + random.nextInt(Math.max(1, life / 2));
        particles.add(pt);
        return pt;
    }

    public void tick() {
        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle pt = particles.get(i);
            pt.prevX = pt.x;
            pt.prevY = pt.y;
            pt.x += pt.vx;
            pt.y += pt.vy;
            pt.vx *= 0.94f;
            pt.vy = pt.vy * 0.94f + gravity;
            if (++pt.age >= pt.life) {
                particles.remove(i);
            }
        }
    }

    public boolean isEmpty() {
        return particles.isEmpty();
    }

    public void render(Painter p, float partial) {
        for (Particle pt : particles) {
            float x = Draw.lerp(partial, pt.prevX, pt.x);
            float y = Draw.lerp(partial, pt.prevY, pt.y);
            float t = (pt.age + partial) / pt.life;
            if (pt.texture != null) {
                // Block chunks don't fade, they just shrink a little before vanishing.
                float s = pt.size * (1 - t * 0.3f);
                p.texture(pt.texture, x - s / 2, y - s / 2, s, s, pt.u, pt.v, 3, 3, 16, 16, pt.color);
            } else {
                float s = pt.size * (1 - t * 0.5f);
                p.fill(x - s / 2, y - s / 2, x + s / 2, y + s / 2, Draw.fade(pt.color, 1.4f - t * 1.4f));
            }
        }
    }
}
