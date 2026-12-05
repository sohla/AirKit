var m = ~model;
var synth;
var nvoices = 8;
var breakpoints = Array.fill(nvoices, { Array.fill(12, { 1.0.rand2 }) });
var durs = Array.fill(nvoices, { Array.fill(12, { 1.0.rand }) });
var segStarts = durs.collect { |r| [0] ++ (r + 0.3).normalizeSum.integrate.drop(-1) };
var bandPos = durs.collect { |r| r.mean };
var phases = 0 ! nvoices;
var lastNow = 0 ! nvoices;
var droneNotes = [25,30,33,37,30,33,28,35] ;
var quietFor = 0;
var armed = false;
var lastTick;
var heardAmp = 0;
var pending = false;
var shown = 0;
var lastShown;

m.accelMassFilteredAttack = 0.1;
m.accelMassFilteredDecay = 0.1;
m.rrateMassFilteredAttack = 0.9;
m.rrateMassFilteredDecay = 0.6;
m.gyroFilteredAttack = 0.3;
m.gyroFilteredDecay = 0.3;

//------------------------------------------------------------

SynthDef(\gendyDroneOld, { |out = 0, amp = 0.0, gate = 1,
	freq = 45, detune = 0.12, ampdist = 1, durdist = 0,
	adparam = 0.001, ddparam = 1, ampscale = 0, durscale = 0.0,
	atk = 2.0, rel = 6.0, glide = 0.6,
	cutoff = 6000, roomsize = 1, revtime = 0.3, revmix = 0.35,
	shelfFreq = 250, shelfDb = -2, ampLagUp = 0.6, ampLagDown = 3.5|

	var env = EnvGen.kr(Env.asr(atk, 1, rel), gate, doneAction: Done.freeSelf);
	var f   = freq.lag(glide);
	var det = detune.lag(glide);

	var voices = {
		Gendy1.ar(ampdist, durdist, adparam, ddparam,
			f, f + (f * det), ampscale, durscale, mul: 1)
	} ! nvoices;

	var dry = (voices.clump(4).sum * nvoices.reciprocal.sqrt).softclip * 3;

	var stereoWet = GVerb.ar(dry.sum * 0.5, roomsize, revtime);
	var wet = stereoWet ++ stereoWet.reverse;
	var sig = (dry * (1 - revmix)) + (wet * revmix);

	sig = LPF.ar(sig, cutoff.clip(120, 18000).lag(glide));
	sig = BLowShelf.ar(sig, shelfFreq, db: shelfDb);

	Out.ar(out, (sig * env * amp.lagud(ampLagUp, ampLagDown)).softclip);
}).add;

SynthDef(\gendyDrone, { |out = 0, amp = 0.0, gate = 1,
	freq = 60, detune = 0.07, ampdist = 1, durdist = 0.9,
	adparam = 0.001, ddparam = 1, ampscale = 0, durscale = 0.2,
	atk = 2.0, rel = 6.0, glide = 0.6,
	cutoff = 6000, roomsize = 1, revtime = 0.1, revmix = 0.35,
	shelfFreq = 90, shelfDb = 10, harmIndex = 0, bwHz = 50|

	var env = EnvGen.kr(Env.asr(atk, 1, rel), gate, doneAction: Done.freeSelf);
	var f   = freq.lag(glide);
	var det = detune.lag(glide);
	var sub = SinOsc.ar(f*0.5,0,0.7);
	// var harmonics = [4, 6, 8, 11.2, 13, 14]; 
	var harmonics = [0,4,5,7,8,11].midiratio * 4; 
	var harmonic = IndexL.kr(LocalBuf.newFrom(harmonics), harmIndex.clip(0, harmonics.size - 1).lag(glide * 6));
	var dry = Splay.arFill(nvoices, {|i|
		Gendy1.ar(ampdist, durdist, adparam, ddparam,
			f, f + (f * det), ampscale, durscale, mul: 1)
	}).softclip * 1;

	var wet = GVerb.ar(dry.sum * 0.5, roomsize, revtime);
	var sig = (dry * (1 - revmix)) + (wet * revmix) + sub;

	sig = LPF.ar(sig, cutoff.clip(120, 18000).lag(glide));
	sig = BLowShelf.ar(sig, shelfFreq, db: shelfDb);
	sig = Resonz.ar(sig, f * harmonic, (bwHz.lag(glide) / (f * harmonic)).clip(0.01, 1), 12, sig) ;

	Out.ar(out, (sig * env * amp.lagud(glide)).softclip);
}).add;

//------------------------------------------------------------
~init = ~init <> {|d|

	~vdef.(\orrery, { |ev, c|
		var mod = ev[\modulation] ? ();
		var voices = mod[\voices] ? (0..(nvoices - 1));
		var cycles = mod[\cycles] ? 2;
		var spin = mod[\spin] ? 0.002;
		var spike = mod[\spike] ? 0.6;
		var fan = mod[\fan] ? 1.4;
		var dullest = mod[\dullest] ? 0.3;
		var fadeDown = mod[\fadeDown] ? 3.5;
		var silentDb = mod[\silentDb] ? -60;
		var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
		var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
		var loud = m.accelMassFiltered.lincurve(0.0, 0.8 * sens, -110, -10, -2).linlin(silentDb, -10, 0, 1) * vol * 0.1;
		var freq = (d.sensors.gyroEvent.y / pi.half).linexp(-1.0, 1.0, 80, 130);
		var detune = m.rrateMassFiltered.lincurve(0.0, 1.2, 0.10, 0.45, -1);
		var cutoff = m.accelMassFiltered.linexp(0.0, 2.0, 700, 9000);
		var bite = cutoff.explin(700, 9000, dullest, 1);
		var now = c[\now];
		var mid = c[\pos];
		var reach = c[\size];
		var fadeDt = (now - (lastShown ? now)).clip(0, 0.25);

		lastShown = now;
		shown = max(loud, shown * exp(log(0.001) * fadeDt / fadeDown));

		voices.do { |v|
			var f = freq * (1 + (detune * bandPos[v]));
			var dt = (now - lastNow[v]).clip(0, 0.25);
			var ring = reach * (1 + (detune * bandPos[v] * fan));
			var pts;
			lastNow[v] = now;
			phases[v] = (phases[v] + (dt * f * spin)).wrap(0, 1);
			if(shown > 0.0001, {
				pts = Array.fill(12 * cycles, { |k|
					var j = k % 12;
					var ang = ((k div: 12) + segStarts[v][j]) / cycles + phases[v] * 2pi;
					var r = ring * (1 + (breakpoints[v][j].softclip * spike * bite * loud));
					mid + Polar(r, ang).asPoint
				});
				c[\render].(pts, 1, shown.sqrt, true);
			});
		};
		nil
	});

	[
		[(0..5), Color.new(1.0, 0.69, 0.0, 0.8), 2.5],
		[[6, 7], Color.new(0.78, 1.0, 0.0, 0.9), 4]
	].do { |group|
		(
			type: \customVisualEvent,
			amp: 0,
			dur: 0.01,
			viewID: d.port,
			shape: \orrery,
			closed: true,
			fill: false,
			sx: 0, sy: 0,
			ex: 0, ey: 0,
			startSize: 300,
			endSize: 300,
			startWidth: 2,
			endWidth: 10,
			startColor: Color.black,
			endColor: Color.black,
			duration: inf,
			modulation: (
				voices: group[0],
				cycles: 2,
				spin: 0.003,
				spike: 0.9,
				fan: 0,
				dullest: 0.7,
				fadeDown: 3.5,
				silentDb: -60,
				amp: 0
			)
		).play;
	};

	synth = Synth(\gendyDroneOld, [\gate, 1, \amp, 0, \freq, droneNotes[0].midicps]);
	m.com.bgColor = Color.white;
	m.com.bgWidth = 0.65;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	synth !? { |x| x.set(\rel, 4.0); x.set(\gate, 0) };
	synth = nil;
};

//------------------------------------------------------------
~next = {|d|
	
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
 	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	
	var amp    = m.accelMassFiltered.lincurve(0.0, 0.8 * sens, -110, -10, -2);
	var freq   = (d.sensors.gyroEvent.y / pi.half).linexp(-1.0, 1.0, 40, 90);
	var detune = m.rrateMassFiltered.lincurve(0.0, 1.2, 0.10, 0.45, -1);
	var cutoff = m.accelMassFiltered.linexp(0.0, 2.0 * sens, 700, 9000);
	
	var durscale = m.accelMassFiltered.lincurve(0.0, 2.0 * sens, 0.1, 1, -9);
	var harmIndex = m.gyroYFiltered.linlin(-1.0, 1.0, 0, 5);
	var quietThresh = 0.01;
	var quietSecs = 0.15;
	var changeDb = -95;
	var ampLagUp = 0.6;
	var ampLagDown = 3.5;
	var now = Main.elapsedTime;
	var dt = now - (lastTick ? now);

	heardAmp = amp.dbamp + ((heardAmp - amp.dbamp) * exp(log(0.001) * dt / if(amp.dbamp > heardAmp, ampLagUp, ampLagDown)));
	quietFor = if(m.accelMassFiltered > quietThresh, { armed = true; 0 }, { quietFor + dt });
	lastTick = now;
	if(armed and: { quietFor >= quietSecs }, { pending = true; armed = false });
	if(pending and: { (heardAmp.ampdb < changeDb) or: { m.accelMassFiltered > quietThresh } }, { droneNotes = droneNotes.rotate(-1); synth !? { |x| x.set(\freq, droneNotes[0].midicps) }; pending = false });
	
	synth !? { |x|
		x.set(\amp, amp.dbamp * vol * 0.5, \ampLagUp, ampLagUp, \ampLagDown, ampLagDown);
		x.set(\durscale, durscale);
		// x.set(\freq, freq * 0.midiratio);
		x.set(\detune, detune);
		x.set(\cutoff, cutoff);
		x.set(\harmIndex, harmIndex);
	};
};

//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;
~plot = { |d,p|

	// [yellow, cyan , magenta]??

	// Velocity
	// [d.sensors.velocity.x, d.sensors.velocity.y, d.sensors.velocity.z] * 30;

	// Acceleration
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z] * 0.1;
	[m.accelMass, m.accelMassFiltered];
	// [heardAmp.ampdb.linlin(-110, -15, 0, 1)];//heard amp
	// [d.sensors.accelEvent.x.abs * d.sensors.accelEvent.y.abs *  m.accelMassFiltered] * 0.5;

	// Rotation
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [[d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z].sumabs];
	// [m.rrateMass, m.rrateMassFiltered];

	// Gyro
	// [(d.sensors.gyroEvent.x / pi)];//roll
	// [(d.sensors.gyroEvent.y / pi.half)];//up down
	// [(d.sensors.gyroEvent.z / pi)];//left right
	// [(d.sensors.gyroEvent.x / pi), (d.sensors.gyroEvent.y / pi.half), (d.sensors.gyroEvent.z / pi)];
  // [m.gyroXFiltered, m.gyroYFiltered, m.gyroZFiltered];
	// [ ((m.gyroZFiltered.fold(-0.5,0.5) * 2)+1) + (m.gyroYFiltered + 1)] - 2 * 0.5 ;
	// [(d.sensors.gyroEvent.y / pi.half).lincurve(-1.0,1.0,-1.0,1.0,3)];
};
