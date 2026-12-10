// The Beat Ball and the Banner Tow (FX1-c): the leaving room gives up what Joybot carries. For the
// ball its light drains toward his fists (the picture is drawn in a little toward them, dims, and
// streaks of its own gradient flow in); for the banner its title's row dims as the letters peel off.
// Then the next room comes up behind as he carries it away.
uniform float uColl;       // 0..1 how much of the leaving room's light has gone into what he carries
uniform float uRow;        // the banner's row, a share of the screen down; below 0: no banner
uniform float uLift;       // 0..1 how much of the title has peeled off
void main() {
    vec2 v = scr();
    vec2 q = (v - uGrab) * vec2(1.0, uAspect);
    float r = length(q);
    float ball = step(uRow, -0.5);
    vec2 ua = uGrab + (v - uGrab) * (1.0 + 0.12 * uColl * ball * exp(-r * 1.5));
    vec3 a = roomA(clamp(ua, 0.0, 1.0));
    float band = (1.0 - ball) * exp(-sq((v.y - uRow) / 0.045)) * uLift;
    a *= 1.0 - 0.78 * uColl - 0.6 * band;
    // the light streaming in: rays of the room's own colours, flowing toward his fists
    float ang = atan(q.y, q.x);
    float ray = pow(noise(ang * 7.0 + 2.0), 3.0) * (0.5 + 0.5 * sin((r + uT * 0.9) * 26.0));
    a += mix(uA1, uA2, v.y) * ray * smoothstep(0.04, 0.5, r) * uColl * (1.0 - uColl) * 1.6 * ball;
    o = vec4(mix(a, roomB(v), smoothstep(0.0, 1.0, uP)), 1.0);
}
