{ num: 90002, name: "Aurora Collapse", type: "Dragon", category: "Special", basePower: 120, accuracy: 95, pp: 5, priority: 0,
  flags: {protect: 1, mirror: 1}, target: "normal", secondary: {chance: 20, status: 'frz'},
  self: {onHit(source) { this.field.setWeather('snowscape', source); }} }
