/*
 * AI Control - lets a local AI play Minecraft.
 * Copyright (C) 2026 Kinggregv2
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package net.kinggregv.aicontrol.client.gui;

import net.minecraft.client.gui.Font;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/** The few drawing calls the node editor needs, the same on every Minecraft version. */
final class Draw {
	//? if >=26.1 {
	final GuiGraphicsExtractor g;

	Draw(GuiGraphicsExtractor g) {
		this.g = g;
	}
	//?} else {
	/*final GuiGraphics g;

	Draw(GuiGraphics g) {
		this.g = g;
	}
	*///?}

	void fill(int x1, int y1, int x2, int y2, int color) {
		g.fill(x1, y1, x2, y2, color);
	}

	void box(int x1, int y1, int x2, int y2, int fill, int border) {
		g.fill(x1, y1, x2, y2, border);
		g.fill(x1 + 1, y1 + 1, x2 - 1, y2 - 1, fill);
	}

	void text(Font font, String s, int x, int y, int color) {
		//? if >=26.1 {
		g.text(font, s, x, y, color, false);
		//?} else {
		/*g.drawString(font, s, x, y, color, false);
		*///?}
	}

	void clip(int x1, int y1, int x2, int y2) {
		g.enableScissor(x1, y1, x2, y2);
	}

	void unclip() {
		g.disableScissor();
	}

	/** Draws what follows moved to (x, y) and scaled by {@code zoom}, until {@link #pop()}. */
	void push(float x, float y, float zoom) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(zoom, zoom);
	}

	void pop() {
		g.pose().popMatrix();
	}
}
