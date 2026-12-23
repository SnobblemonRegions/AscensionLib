{ num: 90006, name: "Turn the Glass", type: "Ghost", category: "Status", basePower: 0, accuracy: true, pp: 5, priority: 0, noPPBoosts: true,
  flags: {}, target: "self", secondary: null,
  onHit(pokemon) {
    const past = (this.glass || []).find(e => e.turn === this.turn - 3);
    if (!past) return false;
    for (const mon of this.getAllActive()) {
      let hp = past.hp[mon.uuid];
      if (hp && this.glassLimit) hp = this.glassLimit(mon, hp);
      if (!hp || mon.fainted || hp === mon.hp) continue;
      const more = hp > mon.hp;
      mon.sethp(hp);
      this.add(more ? '-heal' : '-damage', mon, mon.getHealth);
    }
  } }
