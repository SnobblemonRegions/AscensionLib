-- Clover: Rillaboom drums, vines answer each beat, and the last one brings the jungle up around the target
for beat = 1, 3 do
  animate(user, "physical")
  sound("entity.ender_dragon.flap", 0.8 + beat * 0.15, 1)
  for i = 1, 4 do
    dust("lime", 1.6, circle(16, i * 0.6, near(user, 0, -0.6)))
    dust("green", 1.2, circle(14, i * 0.45 + beat * 0.3, near(target, 0, -0.7)))
    show("leaf", "lime", 1.4, circle(5, i * 0.6, near(user, 0, -0.3), beat * 0.1))
    show("leaf", "green", 2, circle(4, i * 0.45 + beat * 0.3, near(target, 0, -0.5), i * 0.06))
    wait(1)
  end
  wait(2)
end
for i = 1, 10 do
  dust("green", 1.8, circle(7, 1.8 - i * 0.12, near(target, 0, -0.7 + i * 0.28)))
  dust("brown", 1.4, circle(5, 1.3, near(target, 0, -0.7 + i * 0.2)))
  show("leaf", "green", 2, circle(4, 1.7 - i * 0.1, near(target, 0, -0.6 + i * 0.28), i * 0.08))
  wait(1)
end
impact()
sound("impact.grass", 0.8, 1)
if not missed then
  animate(target, "recoil")
  spark("impact_grass", target)
  dust("pink", 1.5, burst(24, 1.8, target), 1, 0.1)
  pop("petal", "pink", 2, target)
  pop("petal", "white", 2, near(target, 0, 0.8))
  -- what was drained flies home
  for i = 1, 10 do
    dust("lime", 1.3, at(1 - i / 10, 0.5, math.sin(i * 0.31) * 1.4), 4, 0.15)
    dust("lime", 1.3, at(1 - i / 10, -0.5, math.sin(i * 0.31) * 1.4), 4, 0.15)
    show("love", "lime", 2, at(1 - i / 10, 0, 0.2 + math.sin(i * 0.31) * 1.4))
    show("petal", "pink", 1.4, near(target, random(-1.5, 1.5), random(0.5, 2)))
    wait(1)
  end
end
