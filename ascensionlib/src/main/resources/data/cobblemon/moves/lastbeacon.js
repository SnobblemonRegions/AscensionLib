{ num: 90004, name: "Last Beacon", type: "Ghost", category: "Special", basePower: 100, accuracy: 100, pp: 5, priority: 0,
  flags: {protect: 1, mirror: 1}, target: "normal",
  secondary: {chance: 100, onHit(target, source, move) { if (source.isActive) target.addVolatile('trapped', source, move, 'trapper'); }} }
