package com.onxon.race1b.fx;

import com.onxon.race1b.config.ModConfig;
import com.onxon.race1b.data.Payment;
import com.onxon.race1b.model.Tier;
import com.onxon.race1b.ui.Draw;
import com.onxon.race1b.util.Text;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Full-screen payment celebrations. Effects play one at a time, in the order they arrived.
 * Payments of $1M and up first fade the screen to black, then the animation starts.
 * Intensity grows with the tier (0 to 8), adding coins, shockwaves, lightning and a screen tint.
 * Each layer is controlled by its own setting in ModConfig.
 */
public final class Celebrations {
	private static final Celebrations INSTANCE = new Celebrations();
	private static final float GRAVITY = 260F;
	private static final float BLACKOUT_SECONDS = 0.6F;
	private static final float BLACKOUT_FADE_IN = 0.75F;
	private static final float REVEAL_SECONDS = 0.35F;
	private static final long BLACKOUT_MIN_AMOUNT = 1_000_000L;
	private static final int[] PALETTE = {0xFFFFD35A, 0xFFFFB02E, 0xFFFFFFFF, 0xFF8EF3FF, 0xFFFFF4C2};

	private final List<Effect> effects = new ArrayList<>();
	private final Random random = new Random();

	private Celebrations() {
	}

	public static Celebrations get() {
		return INSTANCE;
	}

	public void onPayment(Payment payment) {
		ModConfig config = ModConfig.get();
		if (!config.celebrations) {
			return;
		}
		Tier tier = Tier.forAmount(payment.amount);
		if (tier == null || !config.enabledTiers[tier.ordinal()]) {
			return;
		}
		int intensity = tier.ordinal();
		boolean blackout = payment.amount >= BLACKOUT_MIN_AMOUNT;
		Effect effect = new Effect(random, tier.label(), "+" + Text.money(payment.amount), payment.player,
				tier.color(), intensity, 2.0F + intensity * 0.45F, config.celebrationParticles,
				config.screenEffects, blackout);
		if (config.celebrationSounds) {
			effect.onStart = () -> Sounds.payment(tier);
		}
		effects.add(effect);
	}

	public void milestone(long target) {
		ModConfig config = ModConfig.get();
		if (!config.celebrations) {
			return;
		}
		Effect effect = new Effect(random, "MILESTONE REACHED", Text.money(target), null,
				0xFFFFD35A, 6, 4.5F, config.celebrationParticles, config.screenEffects, false);
		if (config.celebrationSounds) {
			effect.onStart = Sounds::milestone;
		}
		effects.add(effect);
	}

	public void render(GuiGraphics g, int width, int height) {
		if (effects.isEmpty()) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		long now = System.currentTimeMillis();
		Effect e = effects.get(0);
		if (e.start < 0L) {
			e.start = now;
		}
		float elapsed = (now - e.start) / 1000F;
		if (elapsed >= e.totalDuration()) {
			effects.remove(0);
			return;
		}
		if (!e.started && elapsed >= e.preDelay) {
			e.started = true;
			if (e.onStart != null) {
				e.onStart.run();
			}
		}
		e.draw(g, font, width, height, elapsed);
	}

	private static final class Effect {
		private final String title;
		private final String subtitle;
		private final String player;
		private final int color;
		private final int intensity;
		private final float duration;
		private final boolean screen;
		/** Seconds of black screen before the animation starts. Zero when there is no blackout. */
		private final float preDelay;
		private final long seed;
		/** Each spark: vx, vy, life, size, palette index. */
		private final float[][] sparks;
		/** Each coin: horizontal position fraction, fall speed, phase. */
		private final float[][] coins;

		long start = -1L;
		boolean started;
		Runnable onStart;

		Effect(Random random, String title, String subtitle, String player, int color, int intensity,
				float duration, boolean particles, boolean screen, boolean blackout) {
			this.title = title;
			this.subtitle = subtitle;
			this.player = player;
			this.color = color;
			this.intensity = intensity;
			this.duration = duration;
			this.screen = screen;
			this.preDelay = blackout ? BLACKOUT_SECONDS : 0F;
			this.seed = random.nextLong();

			int sparkCount = particles ? 24 + intensity * 26 : 0;
			this.sparks = new float[sparkCount][5];
			for (float[] s : sparks) {
				double angle = random.nextDouble() * Math.PI * 2D;
				float speed = (80F + random.nextFloat() * 160F) * (1F + intensity * 0.12F);
				s[0] = (float) Math.cos(angle) * speed;
				s[1] = (float) Math.sin(angle) * speed;
				s[2] = 0.9F + random.nextFloat() * 1.4F;
				s[3] = 1F + random.nextFloat() * 2.5F;
				s[4] = random.nextInt(PALETTE.length);
			}

			int coinCount = particles ? 6 + intensity * 4 : 0;
			this.coins = new float[coinCount][3];
			for (float[] c : coins) {
				c[0] = random.nextFloat();
				c[1] = 110F + random.nextFloat() * 140F;
				c[2] = random.nextFloat() * (float) (Math.PI * 2D);
			}
		}

		float totalDuration() {
			return preDelay + duration;
		}

		/** Black fade-in, then the animation with a short fade out of the black. */
		void draw(GuiGraphics g, Font font, int w, int h, float elapsed) {
			if (elapsed < preDelay) {
				float a = Draw.clamp01(elapsed / (preDelay * BLACKOUT_FADE_IN));
				g.fill(0, 0, w, h, Draw.withAlpha(0xFF000000, a));
				return;
			}
			float t = elapsed - preDelay;
			drawAnimation(g, font, w, h, t);
			if (preDelay > 0F && t < REVEAL_SECONDS) {
				g.fill(0, 0, w, h, Draw.withAlpha(0xFF000000, 1F - t / REVEAL_SECONDS));
			}
		}

		private void drawAnimation(GuiGraphics g, Font font, int w, int h, float t) {
			float fade = Draw.clamp01(Math.min(t * 4F, (duration - t) * 2.2F));

			if (screen && intensity >= 2) {
				float pulse = 0.55F + 0.45F * (float) Math.sin(t * 9F);
				float strength = (0.07F + 0.02F * intensity) * fade * pulse;
				g.fill(0, 0, w, h, Draw.withAlpha(color, strength));
			}

			float cx = w / 2F;
			float cy = h * 0.42F;

			if (screen && intensity >= 5) {
				drawShockwaves(g, cx, cy, w, h, t, fade);
			}

			for (float[] c : coins) {
				float y = -20F + c[1] * t;
				if (y > h) {
					continue;
				}
				float x = c[0] * w + (float) Math.sin(t * 3F + c[2]) * 26F;
				float cw = Math.max(1F, Math.abs((float) Math.cos(t * 6F + c[2])) * 9F);
				g.fill(Math.round(x), Math.round(y), Math.round(x + cw), Math.round(y + 5F),
						Draw.withAlpha(0xFFFFC93C, fade));
				g.fill(Math.round(x), Math.round(y + 4F), Math.round(x + cw), Math.round(y + 5F),
						Draw.withAlpha(0xFF9A6B12, fade));
			}

			for (float[] s : sparks) {
				if (t > s[2]) {
					continue;
				}
				float x = cx + s[0] * t;
				float y = cy + s[1] * t + 0.5F * GRAVITY * t * t;
				if (y < 0F || y > h) {
					continue;
				}
				float a = fade * Draw.clamp01(1F - t / s[2]);
				int c = PALETTE[(int) s[4]];
				g.fill(Math.round(x), Math.round(y), Math.round(x + s[3]), Math.round(y + s[3]),
						Draw.withAlpha(c, a));
			}

			if (screen && intensity >= 3) {
				drawLightning(g, w, h, t, fade);
			}

			drawText(g, font, w, h, t, fade);
		}

		private void drawShockwaves(GuiGraphics g, float cx, float cy, int w, int h, float t, float fade) {
			int rings = intensity >= 8 ? 3 : 2;
			int segments = 72;
			for (int k = 0; k < rings; k++) {
				float rt = t - k * 0.25F;
				if (rt <= 0F) {
					continue;
				}
				float a = fade * Draw.clamp01(1F - rt / 1.5F);
				if (a <= 0F) {
					continue;
				}
				float radius = rt * Math.max(w, h) * 0.42F;
				for (int i = 0; i < segments; i++) {
					double angle = i * Math.PI * 2D / segments;
					int px = Math.round(cx + (float) Math.cos(angle) * radius);
					int py = Math.round(cy + (float) Math.sin(angle) * radius * 0.6F);
					g.fill(px - 2, py - 2, px + 2, py + 2, Draw.withAlpha(0xFFFFD35A, a));
				}
			}
		}

		private void drawLightning(GuiGraphics g, int w, int h, float t, float fade) {
			float beat = t * 6F;
			float phase = beat - (float) Math.floor(beat);
			if (phase > 0.35F) {
				return;
			}
			Random r = new Random(seed + (long) Math.floor(beat) * 7919L);
			float a = fade * (1F - phase / 0.35F);
			int col = Draw.withAlpha(0xFFFFF4C2, a);
			float x = r.nextFloat() * w;
			float y = 0F;
			int steps = 16;
			for (int i = 0; i < steps; i++) {
				float nx = x + (r.nextFloat() - 0.5F) * 46F;
				float ny = y + h * 0.7F / steps;
				drawSegment(g, x, y, nx, ny, col);
				x = nx;
				y = ny;
			}
		}

		private static void drawSegment(GuiGraphics g, float x1, float y1, float x2, float y2, int col) {
			int n = 6;
			for (int i = 0; i <= n; i++) {
				float k = i / (float) n;
				int px = Math.round(x1 + (x2 - x1) * k);
				int py = Math.round(y1 + (y2 - y1) * k);
				g.fill(px - 1, py - 1, px + 2, py + 2, col);
			}
		}

		private void drawText(GuiGraphics g, Font font, int w, int h, float t, float fade) {
			float pop = Draw.clamp01(t * 5F);
			float ease = 1F - (1F - pop) * (1F - pop);
			float titleScale = (intensity >= 8 ? 4.0F : 1.6F + intensity * 0.22F) * (0.75F + 0.25F * ease);
			float titleW = font.width(title) * titleScale;
			float ty = h * 0.28F;
			Draw.scaledText(g, font, title, w / 2F - titleW / 2F, ty, titleScale,
					Draw.withAlpha(color, fade), true);

			float subScale = 1.2F + intensity * 0.12F;
			float subW = font.width(subtitle) * subScale;
			float sy = ty + 10F * titleScale + 6F;
			Draw.scaledText(g, font, subtitle, w / 2F - subW / 2F, sy, subScale,
					Draw.withAlpha(0xFFFFFFFF, fade), true);

			if (player != null) {
				String line = "from " + player;
				float lineW = font.width(line);
				Draw.scaledText(g, font, line, w / 2F - lineW / 2F, sy + 10F * subScale + 4F, 1.0F,
						Draw.withAlpha(0xFFD8C27A, fade), true);
			}
		}
	}
}
