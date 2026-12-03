var m = ~model;
var group;
var fxBus;
var verbSynth;
var quadBus;
var quadVerb;

var beat = 0.8;
var divs = [1, 2, 6, 8];
var notes = [2,4,0,-1,-3].stutter(4) + 24;

m.accelMassFilteredAttack = 0.9;
m.accelMassFilteredDecay = 0.2;
m.rrateMassFilteredAttack = 0.9;
m.rrateMassFilteredDecay = 0.5;
m.gyroFilteredAttack = 0.7;
m.gyroFilteredDecay = 0.7;

//------------------------------------------------------------
SynthDef(\miniDroplet2, {
    |out=0, freq=1000, amp=0.8, pan=0, gate=1, attack=0.001, decay=0.05,
	filterFreq=3000, filterRQ=1, wobble=10|

	  var sig, env;
    env = EnvGen.ar(Env.perc(attack, decay), gate);
    sig = SinOsc.ar(freq * LFPar.ar(wobble,pi/2, 0.1, 1)) * env;
    sig = BPF.ar(sig, filterFreq, filterRQ).tanh;
	// sig = BLowShelf.ar(sig, 90, 0.3, );
	sig = Pan2.ar(sig, pan);
	Out.ar(out, sig * amp);
  	DetectSilence.ar(sig, doneAction: 2);
    // Out.ar(out, PanAz.ar(2, sig, pan, 1, 2, 0.8) * amp);
    // Out.ar(out, Pan2.ar(sig, pan) * amp);
    // Out.ar(out, Mix.ar(sig) * amp);
}).add;

SynthDef(\miniDroplet2Verb, {
    |in=0, out=0, verbOut=2, mix=0.2, room=0.83, damp=0.5, amp=1, gate=1, release=0.5, quadOut=0, quadSend=0|
	var sig = In.ar(in, 2);
	var env = EnvGen.kr(Env.asr(0.01, 1, release), gate, doneAction: 2);
	var wet;
	Out.ar(quadOut, sig * quadSend.lag(0.1));
	// sig = FreeVerb2.ar(sig[0], sig[1], mix, room.clip(0, 0.95), damp);
	wet = LeakDC.ar(FreeVerb2.ar(sig[0], sig[1], 1, room.clip(0, 0.95), damp)) * mix;
	Out.ar(out, sig * (1 - mix) * env * amp);
	Out.ar(verbOut, wet.reverse * env * amp);
}).add;

SynthDef(\miniDroplet2Quad, { |in = 0, out = 0, gate = 1, amp = 0.35, release = 6,
	drywet = 0.82169312169312, predelay = 0.0, bandwidth = 0.80423280342857, decay = 0.89735449685714, damping = 0.56613756557143,
	input_diff_1 = 0.078512552440328, input_diff_2 = 0.1613229053115, decay_diff_1 = 0.40454960396665, decay_diff_2 = 0.80686295991887|
	var env = EnvGen.kr(Env.asr(0.01, 1, release), gate, doneAction: 2);
	var src = In.ar(in, 2);
	var input, local, tank0, tank1;
	var n_out_1, n_out_2, n_out_3, n_out_4, n_out_5, n_out_6;
	var input_diff = [input_diff_1, input_diff_2];
	var dltimes = [0.0047713450488895, 0.0035953092974026, 0.012734787137529, 0.0093074829474816];
	var tankdelays0 = [0.022579886428547, 0.1496253486106, 0.060481838647895, 0.12499579987232];
	var tankdelays1 = [0.030509727495716, 0.14169550754343, 0.089244313027116, 0.10628003091294];
	var outdelaysL = [0.0089378717113, 0.099929437854911, 0.064278754074124, 0.067067638856221, 0.066866032727395, 0.0062833910150869, 0.035818688888142];
	var outdelaysR = [0.011861160579282, 0.12187090487551, 0.041262054366453, 0.089815530392124, 0.070931756325392, 0.011256342192803, 0.0040657235979974];
	var wet, quad;

	decay = decay.clip(0, 0.999).lag(0.5);

	input = Integrator.ar(DelayC.ar(src.mean * bandwidth, 0.08, predelay), coef: 1 - bandwidth);
	dltimes.do { |it, i|
		input = AllpassN.ar(input, it, it, decaytime: input_diff[i.trunc(2) / 2]);
	};

	local = LocalIn.ar(2);

	n_out_1 = AllpassL.ar(input + local[1], 0.4, tankdelays0[0] + LFNoise2.ar(0.7, mul: 0.00025), decaytime: decay_diff_1);
	tank0 = DelayC.ar(n_out_1, tankdelays0[1], tankdelays0[1]);
	n_out_2 = Integrator.ar(tank0 * (1 - damping), damping) * decay;
	n_out_3 = AllpassL.ar(n_out_2, tankdelays0[2], tankdelays0[2], decaytime: decay_diff_2);
	tank0 = DelayC.ar(n_out_3, tankdelays0[3], tankdelays0[3] - ControlDur.ir) * decay;

	n_out_4 = AllpassL.ar(input + local[0], 0.4, tankdelays1[0] + LFNoise2.kr(0.71, mul: 0.00018), decaytime: decay_diff_1);
	tank1 = DelayC.ar(n_out_4, tankdelays1[1], tankdelays1[1]);
	n_out_5 = Integrator.ar(tank1 * (1 - damping), damping) * decay;
	n_out_6 = AllpassL.ar(n_out_5, tankdelays1[2], tankdelays1[2], decaytime: decay_diff_2);
	tank1 = DelayC.ar(n_out_6, tankdelays1[3], tankdelays1[3] - ControlDur.ir) * decay;

	LocalOut.ar([tank0 * -1, tank1 * -1]);

	wet = [
		Mix([
			DelayN.ar(n_out_4, outdelaysL[0]),
			DelayN.ar(n_out_4, outdelaysL[1]),
			DelayN.ar(n_out_5, outdelaysL[2]).neg,
			DelayN.ar(n_out_6, outdelaysL[3])
		]),
		Mix([
			DelayN.ar(n_out_1, outdelaysR[0]),
			DelayN.ar(n_out_1, outdelaysR[1]),
			DelayN.ar(n_out_2, outdelaysR[2]).neg,
			DelayN.ar(n_out_3, outdelaysR[3])
		]),
		Mix([
			DelayN.ar(n_out_4, outdelaysR[4]).neg,
			DelayN.ar(n_out_5, outdelaysR[5]).neg,
			DelayN.ar(n_out_6, outdelaysR[6]).neg
		]),
		Mix([
			DelayN.ar(n_out_1, outdelaysL[4]).neg,
			DelayN.ar(n_out_2, outdelaysL[5]).neg,
			DelayN.ar(n_out_3, outdelaysL[6]).neg
		])
	];

	quad = (wet * drywet) + ((src ++ [0, 0]) * (1 - drywet));
	// Out.ar(out, quad * env * amp);
	Out.ar(out, [quad[1] + quad[2], quad[0] + quad[3]] * 0.5.sqrt * env * amp);
}).add;

//------------------------------------------------------------
~init = ~init <> {
	group = Group.new;
	// m.com.bgColor = Color.black(0.3);


	fxBus = Bus.audio(s, 2);
	quadBus = Bus.audio(s, 2);
	verbSynth = Synth.tail(group, \miniDroplet2Verb, [\in, fxBus, \out, 0, \mix, 0.2, \room, 0.3, \damp, 0.5, \quadOut, quadBus]);
	quadVerb = Synth.tail(group, \miniDroplet2Quad, [\in, quadBus, \out, 2, \drywet, 1]);

	Pdef(m.ptn,
		Pbind(
			\instrument, \miniDroplet2,
			\group, group,
			\out, fxBus,
			\sendGate, false,

			\div,  Pswitch(divs.collect({ |n| Pn(n, n) }),             Pkey(\divIdx)),
			\step, Pswitch(divs.collect({ |n| Pseries(0, 1, n) }),     Pkey(\divIdx)),
			\dur,  Pkey(\div).reciprocal * beat,
			// \root, Pseq([0,5,-2,2,0].stutter(64), inf),
			// \func, Pfunc({ |e| m.com.root = e[\root] }),

			\accent, Pfunc({ |e|
				var st = e[\step] ? 0, dv = e[\div] ? 1;
				if (st == 0, { 0.45 }, {
					if ((dv > 3) and: { st == (dv div: 2) }, { 0.7 }, { 0.45 })
				})
			}),

			\scale, Scale.minor,
			\pick, Pfunc({ |e| if(e[\step] == 0, { 0 }, { (e[\pal] ? 1).rand }) }),
			\note, Pfunc({ |e| notes[e[\pick].clip(0, notes.size - 1)] }),
			// \octave, 2,//Pfunc({ |e| if(e[\step] == 0, { 3 }, { [2,3,4].choose }) }),

			\attack, 0.001,
			\filterRQ, Pwhite(0.5, 1.5),
			\pan, Pwhite(-0.8, 0.8),

			\amp, Pfunc({ |e| (e[\gestAmp] ? 0.12) * (e[\accent] ? 1.0) }),
		);
	);

	Pdef(m.ptn).set(\divIdx, 0);
	Pdef(m.ptn).set(\pal, 1);
	Pdef(m.ptn).set(\gestAmp, 0.22);
	Pdef(m.ptn).set(\decay, 0.3);
	Pdef(m.ptn).set(\filterFreq, 1500);
	Pdef(m.ptn).set(\wobble, 10);

	Pdef(m.ptn).play(quant: beat);

	// m.com.root = 0;
	m.com.bgColor = Color.black;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	Pdef(m.ptn).remove;
	if (verbSynth.notNil) { verbSynth.set(\gate, 0) };
	if (quadVerb.notNil) { quadVerb.set(\gate, 0) };

	fork {
		6.5.wait;
		if (group.notNil) {
			s.bind { group.freeAll };
			s.sync;
			group.free;
			group = nil;
			verbSynth = nil;
			quadVerb = nil;
		};
		if (quadBus.notNil) {
			quadBus.free;
			quadBus = nil;
		};
		if (fxBus.notNil) {
			fxBus.free;
			fxBus = nil;
		};
	};
};

//------------------------------------------------------------
~next = {|d|
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var e = m.accelMassFiltered;
	var idx = e.lincurve(0, 2.0 * sens, 0, divs.size - 1, 1).round.asInteger.clip(0, divs.size - 1);
	var pal = e.lincurve(0, 2.0 * sens, 1, notes.size, 1).round.asInteger.clip(1, notes.size);
	var amp = e.lincurve(0.0, 0.2 * sens, -30, -0, -2);
	
	// var wob = e.lincurve(0, 3.0 * sens, 0.000001, 130, 28);
	// var wob = 400;
	var wob = ((d.sensors.gyroEvent.x / pi).fold(-0.5, 0.5) * 2).lincurve(-1.0, 1.0, 100, 400.0, -2);
	var cut = m.rrateMassFiltered.linexp(0.0, 2.0 * sens, 180, 14000);
	var ring = (d.sensors.gyroEvent.y / pi.half).lincurve(-1.0, 1.0, 0.05, 1.9, 2);
	var oct = (d.sensors.gyroEvent.y.fold(-0.5,0.5) * 2.0).lincurve(-1.0, 1.0, 3, 5, 2).round.asInteger;
	var quadSend = 0.0;//e.lincurve(0, 7.0 * sens, 0, 1, 5);
	var quadDecay = 0.59735449685714;
	if(amp < 22.neg, { amp = 120.neg });

	Pdef(m.ptn).set(\divIdx, idx);
	Pdef(m.ptn).set(\pal, pal);
	Pdef(m.ptn).set(\octave, oct);
	Pdef(m.ptn).set(\gestAmp, amp.dbamp * vol * 0.8);
	Pdef(m.ptn).set(\filterFreq, cut);
	Pdef(m.ptn).set(\decay, ring);
	Pdef(m.ptn).set(\wobble, wob);
	Pdef(m.ptn).set(\root, m.com.root);
	verbSynth !? { |x| x.set(\quadSend, quadSend) };
	quadVerb !? { |x| x.set(\decay, quadDecay) };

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
	// [m.accelMassFiltered.lincurve(0, 3.0, 0, 1, 4)];//quad send
	// [d.sensors.accelEvent.x.abs * d.sensors.accelEvent.y.abs *  m.accelMassFiltered] * 0.5;

	// Rotation
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [[d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z].sumabs];
	// [m.rrateMass, m.rrateMassFiltered];

	// Gyro
	// [(d.sensors.gyroEvent.x / pi)];//roll
	// [(d.sensors.gyroEvent.y / pi.half)];//up down
	// [(d.sensors.gyroEvent.z / pi)];//left right
	// [(d.sensors.gyroEvent.x / pi).fold(-0.5,0.5) * 2];//wobble
	// [(d.sensors.gyroEvent.x / pi), (d.sensors.gyroEvent.y / pi.half), (d.sensors.gyroEvent.z / pi)];
	// [m.gyroXFiltered, m.gyroYFiltered, m.gyroZFiltered];
	// [ ((m.gyroZFiltered.fold(-0.5,0.5) * 2)+1) + (m.gyroYFiltered + 1)] - 2 * 0.5 ;
	// [(d.sensors.gyroEvent.y / pi.half).lincurve(-1.0,1.0,-1.0,1.0,3)];
};
