var m = ~model;
var buffers;
var synth;
var bi = 0;
var armed = true;
var lfoPhase = 0;
var lfoLastNow;
var panPos = 0;
var noteOn = { |amp = 0, rate = 1|
	synth !? { synth.set(\gate, 0) };
	synth = buffers !? { Synth(\nicPrrr4Loop, [\bufnum, buffers[bi], \amp, amp, \rate, rate, \gate, 1, \pos, panPos]) };
};

//------------------------------------------------------------
m.accelMassFilteredAttack = 0.97;
m.accelMassFilteredDecay = 0.25;
m.rrateMassFilteredAttack = 0.8;
m.rrateMassFilteredDecay = 0.3;

//------------------------------------------------------------
SynthDef(\nicPrrr4Loop, { |out = 0, bufnum = 0, amp = 0, rate = 1, gate = 1,
	thresh = 0.3, slopeAbove = 0.1, pos = 0, posLag = 0.1, stereoQuadSpread = 0.125|
	var env = EnvGen.kr(Env.asr(0.3, 1, 0.6), gate, doneAction: Done.freeSelf);
	var sig = PlayBuf.ar(2, bufnum,
		rate.lag(1.3) * BufRateScale.kr(bufnum) * [1,1.008],
		1, 0, loop: 1);
	sig = LeakDC.ar(sig);
	sig = BLowShelf.ar(sig, 70, 0.97,11);

	sig = Compander.ar(sig, sig,
		thresh: thresh,
		slopeBelow: 1,
		slopeAbove: slopeAbove,
		clampTime: 0.01,
		relaxTime: 0.1
	);
	sig = sig.collect({ |x| x.sum }) * env * amp.lag(0.12);
	Out.ar(out, PanAz.ar(4, sig, pos.lag(posLag) + (stereoQuadSpread * [-1, 1])).sum);
}).add;

//------------------------------------------------------------
~init = ~init <> { |d|

	var folder = PathName("~/Downloads/nicSamples/prrr");
	postf("loading samples : % \n", folder);

	buffers = folder.files.select({ |p| p.extension.toLower == "wav" }).collect({ |p|
		Buffer.read(s, p.fullPath)
	});

	fork {
		s.sync;
		if(synth.isNil, { noteOn.() });
		postf("samples loaded : % \n", buffers.size);
	};
	m.com.bgColor = Color.black;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	var old = buffers;
	buffers = nil;
	noteOn.();
	fork {
		1.0.wait;
		old.do({ |buf| buf.free });
	};
};

//------------------------------------------------------------
~next = { |d|

	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var sens = d.params.sensitivity.linexp(0, 1, 4, 0.25);
	var drive = m.accelMassFiltered;
	var amp = drive.lincurve(0, 0.6 * sens, 0, 1, 2);
	var rate = ((d.sensors.gyroEvent.y / pi).fold(-0.5,0.5) * 2.0).linlin(-1, 1, 0.5, 1.23);
	var lfoFreq = 0.1;
	var lfoDepth = drive.lincurve(0, 0.6 * sens, 0, 2, 2);
	var stereoQuadSpread = 0.125;
	var now = Main.elapsedTime;

	lfoPhase = (lfoPhase + ((now - (lfoLastNow ? now)) * lfoFreq)).wrap(0, 1);
	lfoLastNow = now;
	panPos = sin(lfoPhase * 2pi) * lfoDepth;

	synth !? { synth.set(\amp, amp * vol, \rate, rate, \pos, panPos, \stereoQuadSpread, stereoQuadSpread) };

	if(armed and: { buffers.notNil } and: { m.accelMass > (0.25 * sens) }, {
		armed = false;
		bi = (bi + 1) % buffers.size;
		noteOn.(amp * vol, 1);

		// (
		// 	type: \customVisualEvent,
		// 	amp: 0,
		// 	dur: 0.01,
		// 	viewID: d.port,
		// 	shape: \purrRing,
		// 	numPoints: 48,
		// 	fill: false,
		// 	sx: 0, sy: 0, ex: 0, ey: 0,
		// 	startSize: 64,
		// 	endSize: 100,
		// 	startWidth: 6,
		// 	endWidth: 10.4,
		// 	startColor: Color.black,
		// 	endColor: Color.black,
		// 	duration: 0.9,
		// 	modulation: (
		// 		modes: 24,
		// 		depth: 1.22,
		// 		vibHz: 7,
		// 		restAlpha: 0.5,
		// 		amp: 0
		// 	)
		// ).play;
	});

	if(m.accelMass < (0.15 * sens), { armed = true });
};

//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;
~plot = { |d,p|

	// [yellow, magenta, cyan]

	// RAW values
	// Velocity
	// [d.sensors.velocity.x, d.sensors.velocity.y, d.sensors.velocity.z] * 30;
	// Acceleration
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z] * 0.1;
	// Gyro
	// [(d.sensors.gyroEvent.x / pi).fold(-0.5,0.5) * 2];//roll
	// [(d.sensors.gyroEvent.y / pi.half)];//up down
	// [(d.sensors.gyroEvent.z / pi).fold(-0.5,0.5) * 2];//left right

	// MODEL values
	// Acceleration
	// [m.accelMass, m.accelMassFiltered].lincurve(0.0,5.0,0.0,1.0,0);
	// Rotation Rate
	// [m.rrateMass, m.rrateMassFiltered].lincurve(0.0,1.0,0.0,1.0,0);

	// COMPUTED values : this file's own ~next, recomputed
	// [m.accelMassFiltered.lincurve(0, 1.6, 0, 1, 2)];//amp
	// [m.accelMassFiltered.linlin(0, 1.6, 1, 1.22) - 1];//rate
	// [panPos / 2];//pan position

	[m.accelMass * 0.5, m.accelMassFiltered * 0.5];
};
