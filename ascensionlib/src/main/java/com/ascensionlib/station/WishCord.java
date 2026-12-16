package com.ascensionlib.station;

/**
 * Where the cord of wish tags runs: from one of the presenting Jirachi's hands to the other, sagging in the middle, with the three tags hanging from it.
 * Plain geometry, in blocks from the statue's own position, before it is turned: x to the viewer's right, y up, z out towards the viewer. The hands are a
 * point of the statue's model (tools/jirachi_art.py, the present_hand cubes) drawn at the statue's size; WishCordTest holds the two together.
 */
final class WishCord {
    /** The cord ends inside the hand cubes: model units from the model's centre line, floor and centre plane (16 units = 1 model block). */
    static final double HAND_OUT = 8.65, HAND_UP = 5.3, HAND_FORWARD = 4.3;
    /** How far the middle of the cord hangs below the hands, in blocks. */
    static final double SAG = 0.4;
    /** Where the tags hang along the cord, in blocks from the middle, left to right. */
    static final double[] TAGS = {-1.8, 0, 1.8};
    /** The size the tag models are drawn at: each card is 10/16 of this wide and this tall with its string and tassel. */
    static final float TAG_SCALE = 2.5f;

    private WishCord() {}

    private static double blocks(double units) { return units * LandmarkProps.Prop.JIRACHI.scale / 16; }

    /** Half the distance between the hands. */
    static double half() { return blocks(HAND_OUT); }

    /** How far in front of the statue's position the cord runs. */
    static double forward() { return blocks(HAND_FORWARD); }

    /** The cord's height {@code x} blocks from its middle, above the statue's position. */
    static double height(double x) {
        double along = x / half();
        return LandmarkProps.Prop.JIRACHI.lift + blocks(HAND_UP) - SAG * (1 - along * along);
    }

    /** {@code (x, z)} turned {@code yaw} degrees the way an entity facing that way is (0 faces south). */
    static double[] turned(double x, double z, float yaw) {
        double a = Math.toRadians(yaw), cos = Math.cos(a), sin = Math.sin(a);
        return new double[] {x * cos - z * sin, x * sin + z * cos};
    }
}
