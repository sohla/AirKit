var m = ~model;
var synth;
var sub;
var group;
var verbBus;
var verb;
var buffer;
var dead = false;
var mouthVoices = 3;
var squeezeAt = 0.4;
var squeezeSlope = 0.1;
var chew = 0;
var lastNow;

m.accelMassFilteredAttack = 0.99;
m.accelMassFilteredDecay = 0.8;
m.rrateMassFilteredAttack = 0.7;
m.rrateMassFilteredDecay = 0.2;
m.gyroFilteredAttack = 0.7;
m.gyroFilteredDecay = 0.7;

//------------------------------------------------------------

SynthDef(\nicMouth4Grain, {|bufnum=0, out=0, amp=0.5, rate=1, start=0, pan=0, freq=440,
    attack=0.01, decay=0.1, sustain=0.8, release=5.2, gate=1,cutoff=20000, rq=1, rezf=200, pos=0, posLag=0.1, stereoQuadSpread=0.125|

	var lr = rate * BufRateScale.kr(bufnum) * (freq/440.0);
	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, doneAction:2);
	var sig = Splay.arFill(2,{|i|
			Warp1.ar(2, bufnum, start, rate / (1 + (i * 0.1)), 0.3, -1, 8, windowRandRatio:0.3)
	},1,1,0);

	sig = BLowShelf.ar(sig, 4090, 0.67,-10);
  	sig = Compander.ar(sig, sig,
        thresh: 0.1,
        slopeBelow: 1,
        slopeAbove: 0.1,
        clampTime:  0.01,
        relaxTime:  0.01
    );
	sig = sig[0] * env * amp.lagud(1.3,1.3);
    Out.ar(out, PanAz.ar(4, sig, pos.lag(posLag) + (stereoQuadSpread * [-1, 1])).sum);
}).add;

SynthDef(\nicMouthGrain, {|bufnum=0, out=0, amp=0.5, rate=1, start=0, pan=0, freq=440,
    attack=0.01, decay=0.1, sustain=0.8, release=5.2, gate=1,cutoff=20000, rq=1, rezf=200|

	var lr = rate * BufRateScale.kr(bufnum) * (freq/440.0);
	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, doneAction:2);
	var sig = Splay.arFill(4,{|i|
			Warp1.ar(2, bufnum, start, rate / (1 + (i * 0.007)) , 0.19, -1, 6, windowRandRatio:0.0) * (0.2 + (i * 0.4))
	},1,1,0);
  	sig = Compander.ar(sig, sig,
        thresh: 0.4,
        slopeBelow: 1,
        slopeAbove: 0.1,
        clampTime:  0.01,
        relaxTime:  0.01
    );
	sig = sig[0] * env * amp;
    Out.ar(out, sig);
}).add;

SynthDef(\nicMouth4Sub, { |out = 0, gate = 1, freq = 111, amp = 0.4, pan = 0, attack = 0.08, decay = 0.4,
	sustain = 0.8, release = 1.2, pd = 0.3, drive = 1.5, move = 0.5, moveRate = 0.15|
	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, doneAction: 2);
	var lfo = SinOsc.kr(moveRate, Rand(0, 2pi) + [0, 0.5pi]);
	var bend = (pd * (1 + (lfo[0] * move))).clip(0, 2);
	var f = freq * (1 + (lfo[1] * move * 0.006 * [1, -1]));   // L up while R goes down
	var sig = SinOsc.ar(f, SinOsc.ar(f * 2) * bend);
	sig = (sig * drive).tanh / drive.tanh;
	sig = LeakDC.ar(sig) * env * amp.lagud(0.3,0.8);
	Out.ar(out, Balance2.ar(sig[0], sig[1], pan));

}).add;

SynthDef(\nicMouth4Verb, { |in = 0, out = 0, gate = 1, amp = 0.35, release = 6,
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
~init = ~init <> { |d|
	var path = PathName("~/Downloads/nicSamples/nic_disgusting_comp.wav");
	// var path = PathName("~/Downloads/nicSamples/twoNote/nic_47_d#4f4.wav");
	postf("loading sample : % \n", path.fileName);
	buffer = Buffer.read(s, path.fullPath, action:{ |buf|
		postf("buffer alloc [%] \n", buf);
		if(dead.not, { synth = Synth(\nicMouth4Grain,[\out, 0, \bufnum,buf, \rate, 1, \gate, 1 ]) });
	});
	group = Group.new;
	verbBus = Bus.audio(s, 2);
	verb = Synth.tail(group, \nicMouth4Verb, [\in, verbBus, \out, 0, \decay, 0.1]);
	sub = Synth(\nicMouth4Sub, [\out, verbBus, \amp, 0, \gate, 1], group);

	~vdef.(\mouth, { |ev, c|
		var mod = ev[\modulation] ? ();
		var n = ev[\numPoints] ? 40;
		var peakWidth = mod[\peakWidth] ? 0.18;
		var lipPx = mod[\lipPx] ? 14;
		var ripples = mod[\ripples] ? 3;
		var chewHz = mod[\chewHz] ? 1.5;
		var rest = mod[\restAlpha] ? 0.05;
		var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
		var amp = m.accelMassFiltered.linlin(0,4.3 * sens,0.00001,1);
		var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
		var sounding = (m.accelMassFiltered.linlin(0, 2.3 * sens, 0.00001, 1) >= 0.01) and: { vol > 0.001 };
		var rate = m.gyroYFiltered.lincurve(-1.0,1.0,0.1,2.0,0);
		var start = m.gyroZFiltered.lincurve(-1.0,1.0,0.0,1.0,0);
		var a = c[\posStart];
		var b = c[\posEnd];
		var now = c[\now];
		var dt = (now - (lastNow ? now)).clip(0, 0.25);
		var open;

		lastNow = now;
		chew = chew + (dt * rate * chewHz);
		if(amp < 0.01, { amp = 0 });
		open = if(amp > squeezeAt, { squeezeAt + ((amp - squeezeAt) * squeezeSlope) }, { amp });
		open = open / (squeezeAt + ((1 - squeezeAt) * squeezeSlope));

		if(sounding, { mouthVoices.do { |i|
			var gain = 0.2 + (i * 0.4);
			var gap = open * gain * c[\size];
			var lip = { |t, side|
				var shape = sin(pi * t).pow(0.7) * (0.35 + (0.65 * exp(((t - start) / peakWidth).squared.neg)));
				var wob = sin(2pi * ((t * ripples) - (chew / (i + 1)))) * lipPx * (0.2 + open) * sin(pi * t);
				a.blend(b, t) + (0 @ ((gap * shape * side) + wob))
			};
			c[\render].(
				Array.fill(n, { |j| lip.(j / (n - 1), -1) })
				++ Array.fill(n, { |j| lip.(1 - (j / (n - 1)), 1) }),
				0.5 + gain, rest + ((1 - rest) * gain * open.sqrt), true
			);
		}; });
		nil
	});

	(
		type: \customVisualEvent, amp: 0, dur: 0.01, viewID: d.port,
		shape: \mouth,
		sx: -1, ex: 1, sy: -0.0, ey: -0.0,
		startSize: 420, endSize: 420,
		startWidth: 4, endWidth: 2,
		startColor: Color.new(1.0, 0.12, 0.18, 0.9),
		endColor: Color.new(1.0, 0.12, 0.18, 0.9),
		numPoints: 8, fill: false, closed: true,
		duration: inf,
		modulation: (amp: 0, peakWidth: 0.18, lipPx: 14, ripples: 3, chewHz: 1.5, restAlpha: 0.15)
	).play;
	m.com.bgColor = Color.black;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	var dying = synth;
	var dyingBuffer = buffer;
	var freeBuffer = { dyingBuffer !? { postf("buffer dealloc [%] \n", dyingBuffer); dyingBuffer.free } };
	var dyingVerb = verb;
	var dyingGroup = group;
	var dyingBus = verbBus;
	dead = true;
	sub !? { sub.set(\gate, 0) };
	sub = nil;
	verb = nil;
	group = nil;
	verbBus = nil;
	fork {
		1.5.wait;
		dyingVerb !? { dyingVerb.set(\gate, 0) };
		6.5.wait;
		if (dyingGroup.notNil) {
			s.bind { dyingGroup.freeAll };
			s.sync;
			dyingGroup.free;
		};
		dyingBus !? { dyingBus.free };
	};
	synth = nil;
	buffer = nil;
	if(dying.notNil, {
		dying.onFree(freeBuffer);
		dying.set(\gate, 0);
	}, freeBuffer);
};
//------------------------------------------------------------
~next = {|d|
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var amp = m.accelMassFiltered.lincurve(0,2.5 * sens,0.001,1,-2);
	var rate =  m.gyroYFiltered.lincurve(-1.0,1.0,0.5,1.4,0);
	var start = m.gyroZFiltered.lincurve(-1.0,1.0,0.0,1.0,0);
	var subAmp = m.accelMassFiltered.linlin(0, 2.5 * sens, 0.00001, 1);
	var subRate = m.gyroYFiltered.lincurve(-1.0, 1.0, 0.01, 7.0, 0);
	var subDepth = m.accelMassFiltered.lincurve(0, 2.5 * sens, 0.3, 10,-3);
	var subFreq =  m.gyroYFiltered.lincurve(-1.0,1.0, 40.midicps, 44.midicps,0);
	var pos = (d.sensors.gyroEvent.z/pi).fold(-0.5,0.5) * 2;
	var stereoQuadSpread = 0.25 * 0.25;
	
	if(amp < 0.03, {amp = 0});
	if(subAmp < 0.01, {subAmp = 0});

	synth.set(\start, start);
	synth.set(\rate, 2);
	synth.set(\amp, amp * 4 * vol);
	synth.set(\pos, pos, \stereoQuadSpread, stereoQuadSpread);

	sub.set(\amp, 0.4 * vol * subAmp);
	sub.set(\freq, subFreq);
	sub.set(\moveRate, subRate);
	sub.set(\move, subDepth);
	verb !? { |x| x.set(\decay, 0.2, \drywet, 0.9) };

};
//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;
~plot = { |d,p|
	// [m.rrateMass * 0.1, m.rrateMassFiltered * 0.1];
	// [m.accelMass * 0.3, m.accelMassFiltered * 0.5];
	// [m.rrateMassFiltered, m.rrateMassThreshold];
	// [m.rrateMassFiltered, m.rrateMassThreshold, m.accelMassAmp];
	[d.sensors.gyroEvent.x/pi];
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z];
};
