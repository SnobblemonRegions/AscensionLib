-- Otto: a snowstorm hides everything, then the herd breaks out of it
animate(user, "status")
sound("entity.breeze.wind_burst", 0.6, 1)
for i = 1, 12 do
  dust("white", 1.6, near(target, random(-3, 3), random(0, 3), random(-3, 1)), 8, 0.6)
  show("snow", "white", 2, burst(3, 2.4, near(target, 0, 1.2)))
  show("snow", "cyan", 1, burst(3, 2, near(target, 0, 1.6)))
  dust("silver", 1.2, spiral(10, 2.2, 1, near(target, 0, -0.7), near(target, 0, 2.4)))
  wait(1)
end
animate(user, "physical")
for i = 1, 12 do
  local along = i / 12
  for lane = -1, 1 do
    dust("cyan", 2, at(along - math.abs(lane) * 0.08, lane * 1.3, 0.3 + math.abs(math.sin(i * 0.9)) * 0.6), 5, 0.25)
    dust("white", 1.6, at(along - 0.1, lane * 1.3, -0.6), 3, 0.3)
    show("crystal", "cyan", 2, at(along - math.abs(lane) * 0.08, lane * 1.3, 0.3 + math.abs(math.sin(i * 0.9)) * 0.6))
    show("puff", "white", 2, at(along - 0.12, lane * 1.3, -0.5))
  end
  if i % 3 == 0 then sound("entity.generic.explode", 1.6, 0.4) end
  wait(1)
end
impact()
sound("impact.ice", 0.7, 1)
if not missed then
  animate(target, "recoil")
  spark("impact_ice", target)
  pop("crystal", "cyan", 2, target)
  pop("snow", "white", 2, near(target, 0, 0.6))
end
for i = 1, 8 do
  dust("cyan", 1.8, circle(18, i * 0.45, near(target, 0, -0.6)), 1, 0.1)
  dust("white", 1.4, near(target, 0, i * 0.2), 5, 0.8)
  show("snow", "white", 1.6, circle(5, i * 0.4, near(target, 0, 0.4), i * 0.07))
  wait(1)
end
