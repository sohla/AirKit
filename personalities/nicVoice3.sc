var m = ~model;

var samplesLib;
var group;
var fxBus;
var verbSynth;
var quadBus;
var quadVerb;
var rotPos = 0;

//------------------------------------------------------------
// The two recordings are each a RISING WHOLE TONE, not a single note:
//
//   nic_47_d#4f4.wav   D#4 -> F4    anchor 63
//   nic_46_f4g4.wav    F4  -> G4    anchor 65
//
// So the pitch a sample is asked for is the pitch its gesture STARTS on.
// The filename's last underscore field carries both notes; the first of
// them is the anchor.
//
// The two anchors are a whole tone apart, which leaves the odd semitone
// in the middle. Transposing either by a single semitone fills it - and
// because they sit either side of it, E can be reached by pitching f4g4
// DOWN or d#4f4 UP. pickSample alternates between those two answers, so
// the recordings interleave in both directions rather than one always
// winning.
//
// The cell is D# E F F# G, and inside a register no note is more than two
// semitones from a real recording:
//
//   D#  d#4f4  +0      E   alternates -1 / +1      F   f4g4  +0
//   F#  f4g4   +1      G   f4g4       +2
//
// Octaves ride the same rate, so -1 plays at 0.5 and +1 at 2.0 : a 2.1s
// gesture becomes 4.2s low and 1.0s high. That stretch is most of the
// register character and is deliberate.
//------------------------------------------------------------

var noteToMidi = { |noteName|
	var pattern = "([A-G](#|b)?)([0-9])";
	var noteNames = "C C# D D# E F F# G G# A A# B";
	var parts, note, octave, noteIndex;
	parts = noteName.toUpper.findRegexp(pattern);
	if(parts.size < 3, { Error("Invalid note format: %".format(noteName)).throw});
	note = parts[1][1];
	octave = parts[3][1].asInteger;
	note = note.replace("Cb", "B").replace("Db", "C#").replace("Eb", "D#")
	           .replace("Fb", "E").replace("Gb", "F#").replace("Ab", "G#").replace("Bb", "A#");
	noteIndex = noteNames.split($ ).find([note]);
	(octave + 1) * 12 + noteIndex;
};

// "nic_47_d#4f4" -> "D#4" : the first note token of the last field
var firstNoteOf = { |stem|
	var hits = stem.split($_).last.toUpper.findRegexp("[A-G]#?[0-9]");
	if(hits.size < 1, { Error("no note in name: %".format(stem)).throw });
	hits[0][1]
};

var folder = PathName("~/Downloads/nicSamples/twoNote");

var cellBase = 60 + 12;					
var noteSets = [
	[0-12,7,5,2,-2],
	[2-12,5,7,0],

	// [1-12,5,8,0],
	// [0-12,5,-3,9],
	// [2-12,0,-2,5],
	[0,4,6,7,9]-11,
	[0,5,9,11,12,14]-12,
	[1,3,5,7,8,10]-10,
];


// var noteSets = [[0]];

// var octaves = [-2,-1,0,1];			
var octaves = [0];

var lanes = noteSets.flat.asSet.asArray.sort;

//------------------------------------------------------------
// harp1's filter tuning, unchanged
m.accelMassFilteredAttack = 0.99;
m.accelMassFilteredDecay = 0.5;
m.rrateMassFilteredAttack = 0.7;
m.rrateMassFilteredDecay = 0.3;
m.gyroFilteredAttack = 0.7;
m.gyroFilteredDecay = 0.7;

//------------------------------------------------------------
SynthDef(\nicVoice3Sampler, {|bufnum=0, out=0, dryOut=0, dry=0.8, amp=1, rate=1, start=0, pos=0, freq=440,
	attack=0.01, decay=0.1, sustain=0.3, release=3.2, gate=1, rotRate=0.1, width=1|
	var lr = rate * BufRateScale.kr(bufnum) * 0.25;
	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate,doneAction: 2);
	var sig = PlayBuf.ar(2, bufnum, rate: [lr, lr * 1.0017] - 0.02, startPos: start * BufFrames.kr(bufnum), loop: 0);
	// var penv = EnvGen.kr(Env.new([0, 2], [0.27], '\hold'), gate);
	var li = LocalIn.ar(2);
	var tone = SinOsc.ar((freq.cpsmidi - 24).midicps, 0, 0.2) + li;
	var fil = RLPF.ar(sig, freq, 0.1) + tone; 
	var turn = pos + Sweep.kr(0, rotRate * 2);
	var out2;
	// var verb = FreeVerb.ar(fil + sig, mix: 0.4, room: 0.9, damp: 0.2);
	// LocalOut.ar(PitchShift.ar(verb,0.3,12.midiratio,0.007,0.3,1));

	// Out.ar(out, fil + sig * amp * env * 0.5);
	out2 = (fil + sig * amp * env * 0.5).collect(_.sum);
	Out.ar(out, out2);
	Out.ar(dryOut, PanAz.ar(4, out2, turn + (width.clip(0, 1) * 0.25 * [-1, 1])).sum * dry);
}).add;

SynthDef(\nicVoice3Verb, {
    |in=0, out=0, mix=0.2, room=0.83, damp=0.5, amp=1, gate=1, release=0.5, quadOut=0, quadSend=0|
	var sig = In.ar(in, 2);
	var env = EnvGen.kr(Env.asr(0.01, 1, release), gate, doneAction: 2);
	Out.ar(quadOut, sig * quadSend.lag(0.1));
	// sig = FreeVerb2.ar(sig[0], sig[1], mix, room.clip(0, 0.95), damp);
	sig = FreeVerb2.ar(sig[0], sig[1], 1, room.clip(0, 0.95), damp) * mix;
	sig = LeakDC.ar(sig);
	Out.ar(out, sig * env * amp);
}).add;

SynthDef(\nicVoice3Quad, { |in = 0, out = 0, gate = 1, amp = 0.35, release = 6,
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

//------------------------------------------------------------
~vdef.(\oval, { |ev, c|
	var n = ev[\numPoints] ? 32;
	var mod = ev[\modulation] ? ();
	var aspect = mod[\aspect] ? 1;
	Array.fill(n, { |i| var a = i / n * 2pi; c[\pos] + Point(cos(a) * c[\size], sin(a) * c[\size] * aspect) })
});

//------------------------------------------------------------
~init = ~init <> {

	// STRICT ALTERNATION. Going up from cellBase the recordings swap on
	// every semitone : 0 -> sample1, 1 -> sample2, 2 -> sample1 ...
	//
	// samplesLib is sorted by anchor, so sample1 is always d#4f4 (63) and
	// sample2 always f4g4 (65) - not whatever order the folder happened to
	// list. That matters : nearest-neighbour selection used to hand the
	// tie at E to whichever file sorted first, so renaming the files could
	// have flipped it.
	//
	// The cost of alternating rather than choosing the nearest is a bigger
	// stretch on some notes - up to +4 semitones on G, where nearest would
	// have used +2. That is the trade for hearing both recordings.
	var pickSample = { |n|
		var smp = samplesLib[(n - cellBase).mod(samplesLib.size)];
		var shift = n - smp.midiNote;
		(buffer: smp.buffer, rate: shift.midiratio, tag: smp.tag)
	};

	// the sounding midi note : \note is an offset in the cell, \root is the
	// cell base, \octave picks the register - same shape as harp1
	var midiOf = { |e| (e[\note] + e[\root] + (12 * (e[\octave] ? 0))).asInteger };

	group = Group.new;
	fxBus = Bus.audio(s, 2);
	quadBus = Bus.audio(s, 2);
	verbSynth = Synth.tail(group, \nicVoice3Verb, [\in, fxBus, \out, 0, \mix, 0.2, \room, 0.3, \damp, 0.5, \quadOut, quadBus]);
	quadVerb = Synth.tail(group, \nicVoice3Quad, [\in, quadBus, \out, 0, \drywet, 1]);

	// m.com.scaleIdx = 3;

	samplesLib = folder.entries.collect({ |path|
		var stem = path.fileNameWithoutExtension;
		var buffer = Buffer.read(s, path.fullPath, action:{ |buf|
			postf("buffer alloc [%] \n", buf);
		});
		var anchor = noteToMidi.(firstNoteOf.(stem));
		postf("loading sample : %  (gesture starts on midi %)\n", stem, anchor);
		(name: stem, buffer: buffer, midiNote: anchor, tag: stem.split($_).last)
	});

	// low anchor first, so index 0 is always the lower recording
	samplesLib = samplesLib.sort({ |a, b| b.midiNote < a.midiNote });

	//
	// \octave and \range are deliberately NOT Pbind keys - a Pbind key of
	// the same name overrides whatever Pdef.set put in the envir, so ~next
	// could never move the register. \root carries the cell base rather
	// than adding to the Pslide, which is how harp1 does it.
	Pdef(m.ptn,
		Pbind(
			\instrument, \nicVoice3Sampler,
			\group, group,
			\out, fxBus,
			\note, Pn(Plazy({ |e| var cell = noteSets.wrapAt(m.com.scaleIdx ? 0); Pseq(Array.fill(e[\range] ? 1, { |i| cell.wrapAt(i) }), 1) })),
			\root, cellBase,
			\bufnum, Pfunc({ |e| pickSample.(midiOf.(e))[\buffer] }),
			\rate, Pfunc({ |e| pickSample.(midiOf.(e))[\rate] }),
			// the pitch the gesture STARTS on, in Hz. Set explicitly rather
			// than left to the default note/root/octave chain, so it can
			// never drift from the midi note pickSample was handed.
			\freq, Pfunc({ |e| midiOf.(e).midicps }),
			// \start, 0.0,
			// \dur, 0.25,
			// \pan, -1,//Pwhite(-0.5, 0.5),
			\dryOut, 0,
			\dry, 0.8,
			\width, 0,
			\pos, Pfunc({ |e| rotPos = (rotPos + ((e[\dur] ? 0.1) * (e[\rotRate] ? 0.1) * 2)).wrap(-1, 1) }),
			\attack, 0.02,
			\decay, 0.1,
			\sustain, 0.01,
			// \release, 1.8,

			\type, \customVisualEvent,
			\shape, \oval,
			\lane, Pfunc({ |e| lanes.indexOf(e[\note]) ? 0 }),
			\hue, Pfunc({ |e| e[\lane].linlin(0, lanes.size - 1, 0.24, 0.48) }),
			\alpha, Pfunc({ |e| (e[\amp] ? 0).ampdb.linlin(-60, -6, 0.0, 0.7) }),
			\sx, -1,
			\ex, 0,
			\sy, Pfunc({ |e| e[\lane].linlin(0, lanes.size - 1, 0.8, -0.8) }),
			\fan, Pseg([0.3, 1.5, 0.3], [5, 5], \sine, inf),
			\ey, Pfunc({ |e| e[\sy] * e[\fan] }),
			\rotation, 0.5pi,
			\startSize, Pfunc({ |e| (e[\amp] ? 0).ampdb.linlin(-60, -6, 5, 10) }),
			\endSize, Pfunc({ |e| e[\startSize] * 3.3 }),
			\modulation, Pfunc({ |e| (amp: 0, aspect: e[\freq].cpsmidi.linlin(55, 70, 0.5, 2.0)) }),
			\startWidth, 2,
			\endWidth, 1,
			\fill, true,
			\duration, 4,
			\startColor, Pfunc({ |e| Color.hsv(e[\hue], 0.8, 0.95, e[\alpha]) }),
			\endColor, Pfunc({ |e| Color.hsv(e[\hue], 0.8, 0.95, 0.0) }),

			// \func, Pfunc({|e| ~onEvent.(e)}),
			\args, #[]
		);
	);

	// ~next has not run yet, so seed everything it supplies. An unset
	// \range hands Pslide a nil length, which THROWS on the first event -
	// and a throw inside a pattern stream kills the Pdef without ever
	// reaching the console. Silence, no error.
	Pdef(m.ptn).set(\range, 2);
	Pdef(m.ptn).set(\octave, 0);
	Pdef(m.ptn).set(\amp, 0.1);

	Pdef(m.ptn).play(quant: 0.1);
	m.com.bgColor = Color.black;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	var dyingVerb = verbSynth;
	var dyingQuadVerb = quadVerb;
	var dyingLib = samplesLib;
	var dyingGroup = group;
	var dyingFx = fxBus;
	var dyingQuad = quadBus;
	samplesLib = nil;
	group = nil;
	fxBus = nil;
	quadBus = nil;
	Pdef(m.ptn).remove;
	verbSynth = nil;
	quadVerb = nil;

	fork {
		3.7.yield;
		dyingVerb !? { dyingVerb.set(\gate, 0) };
		dyingQuadVerb !? { dyingQuadVerb.set(\gate, 0) };
		6.5.yield;
		dyingGroup !? {
			s.bind { dyingGroup.freeAll };
			s.sync;
			dyingGroup.free;
		};
		dyingFx !? { dyingFx.free };
		dyingQuad !? { dyingQuad.free };
		if(dyingLib.notNil, {
			dyingLib.do({|sample|
				postf("buffer dealloc [%] \n", sample.buffer);
				sample.buffer.free;
				s.sync;
			});
		});
	};
};

//------------------------------------------------------------
~onEvent = {|e| };

//------------------------------------------------------------
// harp1's mappings, unchanged apart from what they drive:
//   accel  -> how far the run slides, and amp
//   gyro x -> which of the three registers
~next = {|d|

	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var move = m.accelMassFiltered.lincurve(0, 2 * sens, 1, noteSets.wrapAt(m.com.scaleIdx ? 0).size, 1);
	var amp = m.accelMassFiltered.lincurve(0, 2 * sens, -40, -10, -1);
	var step = m.gyroXFiltered.fold(-0.5,0.5).linlin(-0.5, 0.5, 0, octaves.size-1).floor;
	var rel = m.accelMassFiltered.lincurve(0, 3 * sens, 3.1, 0.4, -2);
	var oct = (m.gyroYFiltered.fold(-0.5,0.5) * 2.0).linlin(-1.0, 1.0, 1, 4).floor;

	var start = m.accelMassFiltered.lincurve(0, 2 * sens, 0.0, 0.1,0);
	var dur = m.accelMassFiltered.lincurve(0, 3 * sens, 0.5, 0.1,2);
	var quadSend = 0.7;//m.accelMassFiltered.lincurve(0, 7.0 * sens, 0, 1, 5);
	var quadDecay = 0.89735449685714;
	var rotRate = 0.2;((d.sensors.gyroEvent.z / pi).fold(-0.5, 0.5) * 2).linexp(-1.0, 1.0, 0.05, 0.4);

	if(amp < -38, { amp = -90; });

	Pdef(m.ptn).set(\dur, dur);
	Pdef(m.ptn).set(\range, move.asInteger);
	Pdef(m.ptn).set(\amp, amp.dbamp * vol);
	Pdef(m.ptn).set(\octave, oct);
	Pdef(m.ptn).set(\start, start);
	Pdef(m.ptn).set(\release, rel);
	Pdef(m.ptn).set(\rotRate, rotRate);
	
	Pdef(m.ptn).set(\viewID, d.port);
	verbSynth !? { |x| x.set(\quadSend, quadSend) };
	quadVerb !? { |x| x.set(\decay, quadDecay) };
	
	// if(m.accelMassFiltered > 0.05, {
	// 	if(Pdef(m.ptn).isPlaying.not, {
	// 		Pdef(m.ptn).resume(quant: 1);
	// 	});
	// },{
	// 	if(Pdef(m.ptn).isPlaying, {
	// 		Pdef(m.ptn).pause();
	// 	});
	// });
};

//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;
~plot = { |d,p|
	[m.accelMassFiltered.linlin(0, 2, 0, 1), m.gyroXFiltered.fold(-0.5,0.5).linlin(-0.5, 0.5, 0, 1)];
};
