var m = ~model;
var group;
var bass;
var fxBus;
var verbSynth;
var quadBus;
var quadVerb;
var buffer;
var dead = false;
var voiceBusA;
var voiceBusB;
var voiceVerbA;
var voiceVerbB;
var voicePtn = (m.ptn ++ "_voice").asSymbol;

var synthNoteSets = [
	[0,5],
	[2,5],
	[1,5],
	[0,5],
	[-2,5]

] + 12;
var synthNoteOffset = 0;

var voiceNoteSets = [
	[0,2,-2,7],
	[2,5,7,-2],
	[1,5,8],
	[0,5,9],
	[3,5,7]
];
var voiceNoteOffset = 0;
var voiceLanes = (voiceNoteSets.flat + voiceNoteOffset).asSet.asArray.sort;

m.accelMassFilteredAttack = 0.9;
m.accelMassFilteredDecay = 0.9;
// m.accelMassFilteredAttack = 0.99;
// m.accelMassFilteredDecay = 0.8;
m.rrateMassFilteredAttack = 0.99;
m.rrateMassFilteredDecay = 0.6;
m.gyroFilteredAttack = 0.8;
m.gyroFilteredDecay = 0.4;

//------------------------------------------------------------
SynthDef(\melSynthVoice4Bass, {|out=0, freq=65, amp=0, cutoff=300, drive=1, glide=0.12, gate=1|
	var env = EnvGen.kr(Env.asr(0.3, 1, 2), gate, doneAction: 2);
	var f = freq.lag(glide);
	var osc = Mix([Saw.ar(f * [1, 1.004], 0.35).sum, SinOsc.ar(f * 0.5, 0, 0.7), Pulse.ar(f, 0.3, 0.15)]);
	var sig = RLPF.ar(osc, cutoff.lag(0.1).clip(40, 4000), 0.6);
	sig = LeakDC.ar((sig * drive).tanh);
	Out.ar(out, Pan2.ar(sig, 0, amp.lag(0.1) * env));
}).add;

SynthDef(\melSynthVoice4Verb, {
    |in=0, out=0, mix=0.2, room=0.83, damp=0.5, amp=1, gate=1, release=0.5, quadOut=0, quadSend=0|
	var sig = In.ar(in, 2);
	var env = EnvGen.kr(Env.asr(0.01, 1, release), gate, doneAction: 2);
	Out.ar(quadOut, sig * quadSend.lag(0.1));
	sig = FreeVerb2.ar(sig[0], sig[1], mix, room.clip(0, 0.95), damp);
	sig = LeakDC.ar(sig);
	Out.ar(out, sig * env * amp);
}).add;

SynthDef(\melSynthVoice4Quad, { |in = 0, out = 0, gate = 1, amp = 0.35, release = 6,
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
	var wet;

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

	Out.ar(out, ((wet * drywet) + ((src ++ [0, 0]) * (1 - drywet))) * env * amp);
}).add;

SynthDef(\melSynthVoice4Sampler, {|bufnum=0, out=0, amp=0.5, rate=1, start=0, pan=0,
	attack=0.01, decay=0.1, sustain=0.3, release=1.2, gate=1,cutoff=20000, rq=0.9, freq=440|
	var lr = rate * BufRateScale.kr(bufnum);
	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, timeScale: 1,doneAction: 2);
	var sig = PlayBuf.ar(2, bufnum, rate: [lr, lr * 1.003], startPos: start * BufFrames.kr(bufnum), loop: 0);
	var hs = RHPF.ar(sig, [6000,7000], 0.99,13).tanh;
	var sub = SinOsc.ar(freq * 2, LFNoise2.ar(10,10), EnvGen.kr(Env.perc(0.1, release), gate) * 0.04);
	sig = Pan2.ar(Mix.ar(hs[0] + sig[0] + sub), pan, amp * env * 0.5);
	Out.ar(out, sig);
}).add;

SynthDef(\melSynthVoice4VoiceVerb, {|in=0, out=0, gate=1, release=2|
	var env = EnvGen.kr(Env.asr(0.01, 1, release), gate, doneAction: 2);
	var sig = FreeVerb.ar(In.ar(in, 2),0.5,0.8);
	sig = LeakDC.ar(sig);
	Out.ar(out, sig * env);
}).add;

//------------------------------------------------------------
~vdef.(\oval, { |ev, c|
	var n = ev[\numPoints] ? 32;
	var mod = ev[\modulation] ? ();
	var aspect = mod[\aspect] ? 1;
	Array.fill(n, { |i| var a = i / n * 2pi; c[\pos] + Point(cos(a) * c[\size], sin(a) * c[\size] * aspect) })
});

//------------------------------------------------------------
~init = ~init <> {|d|

	var level = {
		var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
		var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
		m.accelMassFiltered.lincurve(0, 2 * sens, 0, 1, -4) * vol
	};
	var path = PathName("~/Downloads/melSamples/mel_sing_dry-005.wav");
	postf("loading sample : % \n", path.fileName);

	m.com.scaleIdx = m.com.scaleIdx ? 3;

	group = Group.new;
	fxBus = Bus.audio(s, 2);
	quadBus = Bus.audio(s, 2);
	voiceBusA = Bus.audio(s, 2);
	voiceBusB = Bus.audio(s, 2);
	bass = Synth.head(group, \melSynthVoice4Bass, [\out, fxBus]);
	verbSynth = Synth.tail(group, \melSynthVoice4Verb, [\in, fxBus, \out, 0, \mix, 0.2, \room, 0.3, \damp, 0.5, \quadOut, quadBus]);
	quadVerb = Synth.tail(group, \melSynthVoice4Quad, [\in, quadBus, \out, 0, \drywet, 1]);
	voiceVerbA = Synth.tail(group, \melSynthVoice4VoiceVerb, [\in, voiceBusA, \out, 0]);
	voiceVerbB = Synth.tail(group, \melSynthVoice4VoiceVerb, [\in, voiceBusB, \out, 2]);

	Pdef(m.ptn,
		Pbind(
			\type, \customVisualEvent,
			\amp, 0,
			\legato, 0.01,
			\baseNote, 36,
			\midinote, Pn(Plazy({ |e| var set = synthNoteSets.wrapAt(m.com.scaleIdx ? 0); Pseq(Array.fill(e[\range] ? 1, { |i| set.wrapAt(i) }) + synthNoteOffset + (e[\baseNote] ? 36), 1) })),
			\pitch, Pfunc({ |e| bass !? { bass.set(\freq, e[\midinote].midicps) }; 1 }),
			\audible, Pfunc({ if(level.() > 0.02, 1, { Rest(0) }) }),

			\shape, \circle,
			\duration, 3.6,
			\sx, 1.neg + Pfunc({|e| e.octave * 0.02}),
			\sy, 1.5 - Pfunc({|e| (e[\midinote] - e[\baseNote]).midiratio * 0.75}),
			\startSize, Pfunc({ level.() * 50 }),
			\endSize, Pfunc({ level.() * 1.4 }),
			\ex, Pkey(\sx),
			\ey, Pkey(\sy),
			\startWidth, 80,
			\endWidth, 30,
			\rotation, pi.half,
		)
	);
	Pdef(m.ptn).play(quant:0.125);

	buffer = Buffer.read(s, path.fullPath, action:{ |buf|
		postf("buffer alloc [%] \n", buf);
		if(dead.not, {
			Pdef(voicePtn,
				Pbind(
					\instrument, \melSynthVoice4Sampler,
					\group, group,
					\bufnum, buf,
					// \octave, Pxrand([0,1,2,1,3,2], inf),
					\note, Pwhite(33,33, inf).floor,
					\pan, Pwhite(-0.9,0.9),
					\start,Pwhite(0.0,0.9),
					\out, Pseq([voiceBusA, voiceBusB], inf),
					// \attack,0.2,
					\decay, 0.2,
					\sustain,0.1,
					\release,1.3,
					\rate, Pn(Plazy({ |e| var set = voiceNoteSets.wrapAt(m.com.scaleIdx ? 0); Pseq((Array.fill(e[\range] ? 1, { |i| set.wrapAt(i) }) + voiceNoteOffset).midiratio, 1) })),
					\baseNote, 72,
					\freq, Pfunc({ |e| (e[\baseNote] + e[\rate].ratiomidi).midicps }),


				\type, \customVisualEvent,
				\shape, \oval,
				\lane, Pfunc({ |e| voiceLanes.indexOf(e[\rate].ratiomidi.round.asInteger) ? 0 }),
				\hue, Pfunc({ |e| e[\lane].linlin(0, voiceLanes.size - 1, 0.0, 0.12) }),
				\alpha, Pfunc({ |e| (e[\amp] ? 0).linlin(0, 0.5, 0.0, 0.7) }),
				\sx, 1,
				\ex, 0,
				\sy, Pfunc({ |e| e[\lane].linlin(0, voiceLanes.size - 1, 0.8, -0.8) }),
				\fan, Pseg([0.3, 1.5, 0.3], [5, 5], \sine, inf),
				\ey, Pfunc({ |e| e[\sy] * e[\fan] }),
				\rotation, 0.5pi,
				\startSize, Pfunc({ |e| (e[\amp] ? 0).linlin(0, 1, 5, 10) }),
				\endSize, Pfunc({ |e| e[\startSize] * 3.3 }),
				\modulation, Pfunc({ |e| (amp: 0, aspect: e[\freq].cpsmidi.linlin(68, 83, 0.5, 2.0)) }),
				\startWidth, 20,
				\endWidth, 1,
				\fill, true,
				\duration, 4,
				\startColor, Pfunc({ |e| Color.hsv(e[\hue], 0.8, 0.95, e[\alpha]) }),
				\endColor, Pfunc({ |e| Color.hsv(e[\hue], 0.8, 0.95, 0.0) }),

					\args, #[],
				)
			);
			Pdef(voicePtn).play(quant:0.125);
		});
	});
	m.com.bgColor = Color.black;
};

~deinit = ~deinit <> {
	var dyingVerbs = [verbSynth, quadVerb, voiceVerbA, voiceVerbB];
	var dyingGroup = group;
	var dyingBass = bass;
	var dyingBuses = [fxBus, quadBus, voiceBusA, voiceBusB];
	var dyingBuffer = buffer;
	dead = true;
	group = nil;
	bass = nil;
	buffer = nil;
	fxBus = nil;
	quadBus = nil;
	voiceBusA = nil;
	voiceBusB = nil;
	verbSynth = nil;
	quadVerb = nil;
	voiceVerbA = nil;
	voiceVerbB = nil;
	Pdef(m.ptn).remove;
	Pdef(voicePtn).remove;
	dyingBass !? { dyingBass.set(\gate, 0) };
	fork{
		2.2.yield;
		dyingVerbs.do { |v| v !? { v.set(\gate, 0) } };
		6.5.yield;
		dyingGroup !? {
			s.bind { dyingGroup.freeAll };
			s.sync;
			dyingGroup.free;
		};
		dyingBuffer !? {
			postf("buffer dealloc [%] \n", dyingBuffer);
			dyingBuffer.free;
			s.sync;
		};
		dyingBuses.do { |b| b !? { b.free } };
	};
};

//------------------------------------------------------------
~next = {|d|

	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var dur = m.accelMassFiltered.lincurve(0, 2 * sens, 0.9, 0.15, -3);
	var amp = m.accelMassFiltered.lincurve(0, 2 * sens, 0, 0.5, -4);
	var cutoff = m.accelMassFiltered.linexp(0, 2 * sens, 120, 1800);
	var drive = m.rrateMassFiltered.linlin(0, 1 * sens, 1, 3);
	var range = m.accelMassFiltered.lincurve(0, 1 * sens, 1, synthNoteSets.wrapAt(m.com.scaleIdx ? 0).size, -2).asInteger;
	var octave = m.gyroYFiltered.lincurve(-1.0, 1.0, 0, 4, 0).asInteger;
	var gain = 0.5;
	var quadSend = 1;//m.accelMassFiltered.lincurve(0, 7.0 * sens, 0, 1, 5);
	var quadDecay = 0.89735449685714;

	var voiceDur = m.accelMassFiltered.lincurve(0, 1 * sens,0.4,0.02,-3);
	var voiceAmp = m.accelMassFiltered.lincurve(0, 2 * sens,0,1,-8);
	var voiceRange = m.accelMassFiltered.lincurve(0, 1 * sens,1,voiceNoteSets.wrapAt(m.com.scaleIdx ? 0).size,-2).asInteger;
	var voiceOctave = m.gyroYFiltered.lincurve(-1.0,1.0,0,4,0).asInteger;
	var voiceBal = 1;//m.gyroYFiltered.lincurve(-1.0,1.0,1,1,0).asInteger;
	var voiceAttack = m.accelMassFiltered.lincurve(0, 2 * sens,0.5,0.003,3);

	if(amp < 0.02, {amp = 0});
	if(voiceAmp < 0.02, {voiceAmp = 0});

	bass !? { bass.set(\amp, amp * vol * gain, \cutoff, cutoff, \drive, drive) };
	verbSynth !? { |x| x.set(\quadSend, quadSend) };
	quadVerb !? { |x| x.set(\decay, quadDecay) };

	Pdef(m.ptn).set(\viewID, d.port);
	Pdef(m.ptn).set(\dur, dur);
	Pdef(m.ptn).set(\range, range);
	Pdef(m.ptn).set(\octave, octave);

	Pdef(voicePtn).set(\viewID, d.port);
	Pdef(voicePtn).set(\dur, voiceDur);
	Pdef(voicePtn).set(\amp, voiceAmp * voiceBal * vol);
	Pdef(voicePtn).set(\range, voiceRange);
	Pdef(voicePtn).set(\octave, voiceOctave);
	Pdef(voicePtn).set(\attack, voiceAttack);

};

//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;

~plot = { |d,p|
	// [m.rrateMass * 0.1, m.rrateMassFiltered * 0.1];
	// [m.accelMass * 0.2, m.rrateMass, (m.rrateMass + m.accelMass) * 0.2];
	// [m.rrateMassFiltered, m.rrateMassThreshold];
	// [m.rrateMass, m.rrateMassFiltered, d.sensors.rrateEvent.x];
	// [d.sensors.gyroEvent.x, d.sensors.gyroEvent.y, d.sensors.gyroEvent.z];
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z];
	//  [ ((m.gyroZFiltered.fold(-0.5,0.5) * 2)+1) + (m.gyroYFiltered + 1)] - 2 * 0.5 ;
	[m.gyroYFiltered];

};
