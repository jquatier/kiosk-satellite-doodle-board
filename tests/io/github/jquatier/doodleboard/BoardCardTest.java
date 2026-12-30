// SPDX-License-Identifier: Apache-2.0
package io.github.jquatier.doodleboard;

/** Run with -ea. The parts of the card that need no canvas. */
public final class BoardCardTest {
    public static void main(String[] args) {
        long minute = 60_000;
        assert BoardCard.ago(0, 30_000).equals("now");
        assert BoardCard.ago(0, 10 * minute).equals("10m");
        assert BoardCard.ago(0, 59 * minute).equals("59m");
        assert BoardCard.ago(0, 180 * minute).equals("3h");
        assert BoardCard.ago(0, 49 * 60 * minute).equals("2d");
        assert BoardCard.ago(5, 0).equals("now") : "a clock set back is not the past";

        assert BoardCard.color("#FFF3D6") == 0xFFFFF3D6;
        assert BoardCard.color("#abc") == 0xFFAABBCC;
        assert BoardCard.color("#11223380") == 0xFF112233 : "a canvas is not see-through";
        assert BoardCard.color("amber") == 0xFFFFC107;
        assert BoardCard.color("default") == null && BoardCard.color("") == null && BoardCard.color(null) == null && BoardCard.color(7) == null;
        assert BoardCard.color("rgb(1,2,3)") == null;

        long noon = 1_800_000_000_000L;
        assert !BoardCard.when(noon, noon).equals(BoardCard.when(noon - 3 * 24 * 60 * minute, noon)) : "another day reads as a date";
        System.out.println("BoardCardTest passed");
    }
}
