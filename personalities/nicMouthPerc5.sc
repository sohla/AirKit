var m = ~model;
var group;
var samplesLib;
var lanes;
var dulcimerLib;
var dulcimerStep = 0;
var dulcimerNotes = [38];
var dulcimerFolder = PathName("~/Downloads/cotf_samples/Celtic Hammered Dulcimer");
var dulcimerFilter = "Dlcmr-hrd";
var hitType = (\customEvent_ ++ m.ptn).asSymbol;
var trail = 0;
var lastTick;

var folder = PathName("~/Downloads/nicSamples/mwp");

var beat = 0.085 ;
var pool = [0, 3, 5, 7, 10];

var laneSplits = [55, 72];
var laneY = [0.5, 0, -0.5];
var lanePan = [0, -0.3, 0.3];

var grids = [
	[
		[1,0,0,0, 0,0,0,0, 0,0,0,0, 0,0,0,0],
		[1,0,0,0, 0,0,0,0, 1,0,0,0, 0,0,0,0],
		[1,0,0,0.5, 0,0,1,0, 1,0,0,0, 0,0,0.5,0],
		[1,0,0.5,1, 0,0,1,0, 1,0,0.5,0, 0,1,1,0]
	],
	[
		[0,0,0,0, 0,0,0,0, 0,0,0,0, 0,0,0,0],
		[0,0,0,0, 1,0,0,0, 0,0,0,0, 1,0,0,0],
		[0,0,0,0, 1,0,0,0.5, 0,0,0,0, 1,0,0,0],
		[0,0,0.5,0, 1,0,0,0.5, 0,0.5,0,0, 1,0,0.5,0.5]
	],
	[
		[0,0,0,0, 0,0,0,0, 0,0,0,0, 0,0,0,0],
		[0,0,1,0, 0,0,1,0, 0,0,1,0, 0,0,1,0],
		[1,0,1,0, 1,0,1,0, 1,0,1,0, 1,0,1,0.5],
		[1,0.5,1,0.5, 1,0.5,1,0.5, 1,0.5,1,0.5, 1,0.5,1,1]
	]
];

var noteToMidi = { |noteName|
	var noteNames = "C C# D D# E F F# G G# A A# B";
	var parts = noteName.findRegexp("([A-G](#|b)?)([0-9])");
	var note, octave;
	if(parts.size < 3, { Error("Invalid note format: %".format(noteName)).throw });
	note = parts[1][1];
	octave = parts[3][1].asInteger;
	note = note.replace("Cb", "B").replace("Db", "C#").replace("Eb", "D#")
		.replace("Fb", "E").replace("Gb", "F#").replace("Ab", "G#").replace("Bb", "A#");
	(octave + 1) * 12 + noteNames.split($ ).find([note]);
};

var parseDulcimerNote = { |fileStem|
	var parts = fileStem.findRegexp("([A-G](#|b)?[0-9])[a-z]?$");
	if(parts.size < 2, { Error("Invalid dulcimer note format: %".format(fileStem)).throw });
	noteToMidi.(parts[1][1]);
};

var snapToPool = { |midi|
	pool.collect({ |p| p + (12 * ((midi - p) / 12).round) }).minItem({ |t| (t - midi).abs })
};

//------------------------------------------------------------
m.accelMassFilteredAttack = 0.99;
m.accelMassFilteredDecay = 0.6;
m.gyroFilteredAttack = 0.7;
m.gyroFilteredDecay = 0.7;

//------------------------------------------------------------
SynthDef(\nicMouthPerc5, { |out = 0, bufnum = 0, amp = 0.3, vel = 1, rate = 1, start = 0.065, pan = 0,
	attack = 0.002, decay=0.02, sustain = 0.1, release = 0.0003, gate=1, speaker = 0|
	// var env = EnvGen.kr(Env.new([0, 1, 1, 0], [attack, sustain, release]), doneAction: 2);////~~!!!!
  	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, doneAction: 2);
	var sig = PlayBuf.ar(2, bufnum, rate * BufRateScale.kr(bufnum), startPos: start * BufFrames.kr(bufnum));
	sig = HPF.ar(sig, 90);
	// Out.ar(out, Balance2.ar(sig[0], sig[1], pan, amp * vel * env));
	Out.ar(out + speaker, sig.sum * 0.2 * amp * vel * env);
}).add;

SynthDef(\nicMouthPerc5Dulcimer, {|out=0, bufnum=0, amp=0.2, rate=1, fromRate=1, start=0, pan=0,
    attack=0.002, sustain=0.2, release=1.2, freq=440, fromFreq=440, slide=0.1, subamp = 0.9|
	var env = EnvGen.kr(Env.new([0, 1, 1, 0], [attack, sustain, release]), doneAction: 2);
	var glideRate = XLine.kr(fromRate, rate, slide);
	var glideFreq = XLine.kr(fromFreq, freq, slide);
	var sig = PlayBuf.ar(2, bufnum,
		rate: glideRate * BufRateScale.kr(bufnum) * [1, 1.007],
		startPos: start * BufFrames.kr(bufnum), loop: 0);
	var tone = SinOsc.ar(glideFreq * [1,1.006] * 0.5 * LFCub.ar(1 * amp * 0.5,0, 0.1 * amp, 2), 0, subamp);
	var mix = (sig + tone) * amp * env * 0.75;
	Out.ar(out, mix);
}).add;

//------------------------------------------------------------
~vdef.(\splotch, { |ev, c|
	var mod = ev[\modulation] ? ();
	var lumps = mod[\lumps] ? [];
	var drops = mod[\drops] ? [];
	var bleed = mod[\bleed] ? 2;
	var bleedGrow = mod[\bleedGrow] ? 0.15;
	var bleedAlpha = mod[\bleedAlpha] ? 0.3;
	var n = ev[\numPoints] ? 48;
	var blob = { |pos, r| Array.fill(n, { |i| var a = i / n * 2pi; pos + Polar(r * (1 + lumps.sum({ |l| l[1] * sin((a * l[0]) + l[2]) })), a).asPoint }) };
	bleed.do({ |j| c[\render].(blob.(c[\pos], c[\size] * (1 + ((bleed - j) * bleedGrow))), 1, bleedAlpha / (bleed - j)) });
	c[\render].(blob.(c[\pos], c[\size]), 1, 1);
	drops.do({ |d| c[\render].(blob.(c[\pos] + Polar(c[\size] * d[1], d[0]).asPoint, c[\size] * d[2]), 1, 1) });
	nil
});

//------------------------------------------------------------
~init = ~init <> {
	var solo = nil;
	var looks = (
		'nic_07_g2':  (hue: 0.98, sat: 0.85, val: 0.70, alpha: 0.85, scale: 1.5, spread: 1.25, lump: 0.25, drops: 2, bleed: 3),
		'nic_09_g2':  (hue: 0.03, sat: 0.90, val: 0.80, alpha: 0.85, scale: 1.4, spread: 1.30, lump: 0.30, drops: 3, bleed: 3),
		'nic_11_b2':  (hue: 0.08, sat: 0.90, val: 0.90, alpha: 0.80, scale: 1.3, spread: 1.20, lump: 0.20, drops: 1, bleed: 2),
		'nic_10_c4':  (hue: 0.13, sat: 0.85, val: 0.90, alpha: 0.80, scale: 1.0, spread: 1.20, lump: 0.25, drops: 3, bleed: 2),
		'nic_12_c#4': (hue: 0.30, sat: 0.70, val: 0.70, alpha: 0.80, scale: 1.0, spread: 1.15, lump: 0.15, drops: 2, bleed: 2),
		'nic_13_e4':  (hue: 0.45, sat: 0.80, val: 0.70, alpha: 0.80, scale: 0.9, spread: 1.25, lump: 0.30, drops: 4, bleed: 2),
		'nic_14_f#4': (hue: 0.55, sat: 0.85, val: 0.85, alpha: 0.80, scale: 0.9, spread: 1.20, lump: 0.20, drops: 2, bleed: 2),
		'nic_15_c5':  (hue: 0.62, sat: 0.85, val: 0.85, alpha: 0.75, scale: 0.8, spread: 1.30, lump: 0.25, drops: 5, bleed: 1),
		'nic_17_d#5': (hue: 0.70, sat: 0.75, val: 0.80, alpha: 0.75, scale: 0.8, spread: 1.20, lump: 0.15, drops: 3, bleed: 1),
		'nic_08_f5':  (hue: 0.78, sat: 0.70, val: 0.85, alpha: 0.75, scale: 0.7, spread: 1.25, lump: 0.30, drops: 4, bleed: 1),
		'nic_06_f#5': (hue: 0.85, sat: 0.80, val: 0.90, alpha: 0.75, scale: 0.7, spread: 1.20, lump: 0.20, drops: 6, bleed: 1),
		'nic_05_d6':  (hue: 0.92, sat: 0.65, val: 0.95, alpha: 0.70, scale: 0.6, spread: 1.30, lump: 0.25, drops: 5, bleed: 1),
		'default':    (hue: 0.00, sat: 0.00, val: 0.30, alpha: 0.80, scale: 1.0, spread: 1.20, lump: 0.20, drops: 2, bleed: 2)
	);

	var findClosestDulcimer = { |targetMidi|
		var closest = dulcimerLib.minItem({ |sample| (sample.midiNote - targetMidi).abs });
		(buffer: closest.buffer, rate: (targetMidi - closest.midiNote).midiratio)
	};

	group = Group.new;

	dulcimerLib = dulcimerFolder.entries
		.select({ |path| path.fileName.contains(dulcimerFilter) })
		.collect({ |path|
			(midiNote: parseDulcimerNote.(path.fileNameWithoutExtension), buffer: Buffer.read(s, path.fullPath, action: { |buf| postf("buffer alloc [%] \n", buf) }))
		});

	Event.addEventType(hitType, {
		var note, found;
		var echo = currentEnvironment.copy.put(\type, \note);
		var gap = (~echoGap ? 3) * beat;
		var feedback = ~echoFeedback ? 0.8;
		var echoMax = ~echoMax ? 12;
		~type = \customVisualEvent;
		currentEnvironment.play;
		if(dulcimerLib.size > 0, {
			note = dulcimerNotes.wrapAt(dulcimerStep) + (~root ? 0);
			dulcimerStep = dulcimerStep + 1;
			found = findClosestDulcimer.(note);
			(instrument: \nicMouthPerc5Dulcimer, group: group, bufnum: found[\buffer], rate: found[\rate], fromRate: found[\rate], freq: note.midicps, fromFreq: note.midicps, amp: ~amp * ~vel.value * (~dulcimerAmp ? 1), pan: ~pan).play;
		});
		fork {
			var i = 1;
			while({ lanes.notNil and: { i <= echoMax } and: { (trail * feedback.pow(i)) > -60.dbamp } }, {
				gap.wait;
				if(lanes.notNil, { echo.copy.put(\amp, trail * feedback.pow(i)).play });
				i = i + 1;
			});
		};
	});

	samplesLib = folder.entries.select({ |p| p.extension == "wav" and: { solo.isNil or: { p.fileNameWithoutExtension.asSymbol == solo } } }).collect({ |path|
		var stem = path.fileNameWithoutExtension;
		var midiNote = noteToMidi.(stem.split($_).last.toUpper);
		var buffer = Buffer.read(s, path.fullPath, action: { |buf| postf("buffer alloc [%] \n", buf) });
		postf("loading mouth perc : % (midi %) \n", stem, midiNote);
		(name: stem, buffer: buffer, midiNote: midiNote, look: looks[stem.asSymbol] ?? { looks[\default] })
	});

	lanes = [
		samplesLib.select({ |smp| smp.midiNote < laneSplits[0] }),
		samplesLib.select({ |smp| smp.midiNote >= laneSplits[0] and: { smp.midiNote < laneSplits[1] } }),
		samplesLib.select({ |smp| smp.midiNote >= laneSplits[1] })
	];

	Pdef(m.ptn,
		Ppar(lanes.collect({ |laneSamples, lane|
			Pbind(
				\instrument, \nicMouthPerc5,
				\group, group,
				\dur, beat,

				\step, Pseries(0, 1, inf) % 16,
				\vel, Pfunc({ |e| var v = grids[lane][e[\level] ? 0][e[\step]]; if(v > 0, { v }, { Rest(0) }) }),
				\smp, Pfunc({ laneSamples.choose }),
				\bufnum, Pfunc({ |e| e[\smp].buffer }),
				\rate, Pfunc({ |e| (snapToPool.(e[\smp].midiNote) - e[\smp].midiNote).midiratio }),
				\pan, lanePan[lane],
				\root, Pseq([0,-7,-7,-4].stutter(60), inf),
				\speaker, Pfunc({ 4.rand }),
				\decay, 0.5,
				\sustain, 0.1,
				\release, 0.1,
				\legato, 0.1,

				\type, hitType,
				\dulcimerAmp, 0.04,
				\echoGap, 2,
				\echoFeedback, 0.5,
				\echoMax, 6,
				\shape, \splotch,
				\fill, false,
				\look, Pfunc({ |e| e[\smp][\look] }),
				\sx, Pfunc({ |e| ((e[\step] + 0.5) / 16 * 1.8) - 0.9 + 0.03.rand2 }),
				\ex, Pkey(\sx),
				\sy, Pfunc({ laneY[lane] + 0.08.rand2 }),
				\ey, Pkey(\sy),
				\startSize, Pfunc({ |e| e[\vel].value * 40 * e[\look][\scale] }),
				\endSize, Pfunc({ |e| e[\startSize] * e[\look][\spread] }),
				\startWidth, 1,
				\endWidth, 1,
				// \startColor, Pfunc({ |e| var k = e[\look]; Color.hsv(k[\hue], k[\sat], k[\val], k[\alpha]) }),
				// \endColor, Pfunc({ |e| var k = e[\look]; Color.hsv(k[\hue], k[\sat], k[\val] * 0.7, 0.0) }),
				\startColor, Color.white,
				\endColor, Color.black.alpha_(0),
				\modulation, Pfunc({ |e| var k = e[\look]; (amp: 0, bleed: k[\bleed], lumps: Array.fill(3, { |i| [i + 2, rrand(0.0, k[\lump]), 2pi.rand] }), drops: Array.fill(rrand(0, k[\drops]), { [2pi.rand, rrand(1.2, 2.2), rrand(0.08, 0.25)] })) }),
				\duration, beat * 2,

				\args, #[],
			)
		}).select({ |ptn, lane| lanes[lane].notEmpty }))
	);

	Pdef(m.ptn).set(\level, 0);
	Pdef(m.ptn).set(\amp, 0);
	Pdef(m.ptn).play(quant: beat);
	m.com.bgColor = Color.black;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	var dyingDulcimer = dulcimerLib;
	dulcimerLib = nil;
	lanes = nil;
	Pdef(m.ptn).remove;
	Event.eventTypes.removeAt(hitType);
	fork {
		if (group.notNil) {
			s.bind { group.freeAll };
			s.sync;
			group.free;
			group = nil;
		};
		if (samplesLib.notNil) {
			samplesLib.do({ |smp|
				postf("buffer dealloc [%] \n", smp.buffer);
				smp.buffer.free;
				s.sync;
			});
			samplesLib = nil;
		};
		dyingDulcimer.do({ |smp|
			postf("buffer dealloc [%] \n", smp.buffer);
			smp.buffer.free;
			s.sync;
		});
	};
};

//------------------------------------------------------------
~next = {|d|
	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var level = m.accelMassFiltered.lincurve(0, 2.5 * sens, 0, 3, 7).round.asInteger.clip(0, 3);
	var amp = m.accelMassFiltered.lincurve(0, 2.0 * sens, -25, 6, -1);
	var trailLagUp = 0.05;
	var trailLagDown = 2;
	var now = Main.elapsedTime;
	var dt = now - (lastTick ? now);

	if(amp < 23.neg, { amp = 110.neg });
	trail = (amp.dbamp * vol) + ((trail - (amp.dbamp * vol)) * exp(log(0.001) * dt / if((amp.dbamp * vol) > trail, trailLagUp, trailLagDown)));
	lastTick = now;

	Pdef(m.ptn).set(\viewID, d.port);
	Pdef(m.ptn).set(\level, level);
	Pdef(m.ptn).set(\amp, amp.dbamp * vol);
};

//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;
~plot = { |d,p|

	// Velocity
	// [d.sensors.velocity.x, d.sensors.velocity.y, d.sensors.velocity.z] * 30;

	// Acceleration
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z] * 0.1;
	[m.accelMass, m.accelMassFiltered];

	// Rotation
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [m.rrateMass, m.rrateMassFiltered];

	// Gyro
	// [(d.sensors.gyroEvent.x / pi)];//roll
	// [(d.sensors.gyroEvent.y / pi.half)];//up down
	// [(d.sensors.gyroEvent.z / pi)];//left right

	// COMPUTED values : this file's own ~next, recomputed
	// [m.accelMassFiltered.lincurve(0, 1.25, 0, 3, 7).round / 3];//level
	// [trail];//trailing echo amp
};
