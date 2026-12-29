-- Hild: Blaziken leaps out of a ring of lava and comes down as a comet
animate(user, "status")
sound("entity.ender_dragon.growl", 1.4, 0.6)
for i = 1, 8 do
  dust("orange", 1.7, circle(20, 2.2 - i * 0.2, near(user, 0, -0.7)))
  dust("red", 1.4, near(user, 0, i * 0.35), 6, 0.3)
  show("fire", "orange", 2, circle(6, 2.2 - i * 0.2, near(user, 0, -0.4), i * 0.05))
  wait(1)
end
animate(user, "physical")
for i = 1, 7 do
  dust("gold", 2, at(i / 20, 0, i * 0.95), 6, 0.2)
  show("fire", "gold", 2, burst(3, 0.3, at(i / 20, 0, i * 0.9)))
  wait(1)
end
wait(4)
for i = 1, 10 do
  local left = 1 - i / 10
  local place = near(target, 0, left * 7, left * -4)
  dust("red", 2.4, burst(14, 0.8, place))
  dust("gold", 1.8, burst(8, 0.4, place))
  dust("orange", 1.6, near(place, 0, 0.9, -0.5), 8, 0.35)
  show("fire", "red", 2, burst(5, 0.7, place))
  show("fire", "gold", 2, burst(3, 0.4, near(place, 0, 0.8, -0.5)))
  show("puff", "black", 2, near(place, 0, 1.6, -1))
  wait(1)
end
impact()
sound("entity.generic.explode", 0.7, 1)
sound("impact.fire", 0.8, 1)
if not missed then
  animate(target, "recoil")
  spark("impact_fire", target)
  pop("fire", "gold", 2, target)
end
pop("stone", "brown", 2, target)
pop("fire", "orange", 2, near(target, 0, 0.5))
for i = 1, 10 do
  show("fire", "orange", 2, circle(7, i * 0.42, near(target, 0, -0.4), i * 0.05))
  dust("orange", 2, circle(22, i * 0.45, near(target, 0, -0.6)), 1, 0.1)
  dust("red", 1.8, near(target, 0, i * 0.35), 6, 0.35)
  wait(1)
end
