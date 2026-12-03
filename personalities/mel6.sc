var m = ~model;
var synth;
var sub;
var buffer;
var dead = false;
var grainRand = 0.3;

m.accelMassFilteredAttack = 0.99;
m.accelMassFilteredDecay = 0.8;
m.rrateMassFilteredAttack = 0.7;
m.rrateMassFilteredDecay = 0.2;
m.gyroFilteredAttack = 0.7;
m.gyroFilteredDecay = 0.7;

//------------------------------------------------------------
SynthDef(\mel6Grain, {|bufnum=0, out=0, amp=0.5, rate=1, start=0, pan=0, freq=440,
    attack=0.01, decay=0.1, sustain=0.8, release=5.2, gate=1,cutoff=20000, rq=1, rezf=200, pos=0, posLag=0.1, stereoQuadSpread=0.125|

	var lr = rate * BufRateScale.kr(bufnum) * (freq/440.0);
	var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, doneAction:2);
	var sig = Splay.arFill(2,{|i|
			Warp1.ar(2, bufnum, start, rate * (i+1), 0.3, -1, 8, windowRandRatio:0.3)
	},1,1,0);

	sig = BLowShelf.ar(sig, 90, 0.97,11);
  	sig = Compander.ar(sig, sig,
        thresh: 0.1,
        slopeBelow: 1,
        slopeAbove: 0.1,
        clampTime:  0.01,
        relaxTime:  0.01
    );
	sig = sig[0] * env * amp;
    Out.ar(out, PanAz.ar(4, sig, pos.lag(posLag) + (stereoQuadSpread * [-1, 1])).sum);
}).add;

//------------------------------------------------------------


SynthDef(\sub, { |out = 0, gate = 1, freq = 111, amp = 0.4, pan = 0, attack = 0.08, decay = 0.4,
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

//------------------------------------------------------------
~init = ~init <> {|d|
	var path = PathName("~/Downloads/melSamples/mel_mouth2.wav");
	postf("loading sample : % \n", path.fileName);
	buffer = Buffer.read(s, path.fullPath, action:{ |buf|
		postf("buffer alloc [%] \n", buf);
		if(dead.not, { synth = Synth(\mel6Grain,[\out, 0, \bufnum,buf, \rate, 1, \gate, 1 ]) });
	});
	sub = Synth(\sub, [\out, 0, \amp, 0, \gate, 1]);

	// m.com.bgColor = Color.red(0.2);
	


	m.com.bgColor = Color.black;
};

//------------------------------------------------------------
~deinit = ~deinit <> {
	var dying = synth;
	var dyingBuffer = buffer;
	var freeBuffer = { dyingBuffer !? { postf("buffer dealloc [%] \n", dyingBuffer); dyingBuffer.free } };
	dead = true;
	sub !? { sub.set(\gate, 0) };
	sub = nil;
	synth = nil;
	buffer = nil;
	if(dying.notNil, {
		dying.onFree(freeBuffer);
		dying.set(\gate, 0);
	}, freeBuffer);
};
//------------------------------------------------------------
~next = {|d|
	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var amp = m.accelMassFiltered.linlin(0, 2.5 * sens,0.00001,1);
	var rate =  m.gyroYFiltered.lincurve(-1.0,1.0,0.1,1.0,0);
	var start = m.gyroZFiltered.lincurve(-1.0,1.0,0.0,1.0,0);
	var sp = m.gyroZFiltered.lincurve(-1.0,1.0,0,3,0);
	var pos = (d.sensors.gyroEvent.z/pi).fold(-0.5,0.5) * 2;
	var stereoQuadSpread = 0.25 * 0.25;
	var subRate = m.gyroYFiltered.lincurve(-1.0, 1.0, 0.01, 7.0, 0);
	var subDepth = m.accelMassFiltered.lincurve(0, 2.5 * sens, 0.3, 10,-3);
	var subFreq =  m.gyroYFiltered.lincurve(-1.0,1.0, 28.midicps, 32.midicps,0);

	if(amp < 0.01, {amp = 0});

	synth.set(\start, start);
	synth.set(\rate, rate);
	synth.set(\amp, amp * 20 * vol);
	synth.set(\pos, pos, \stereoQuadSpread, stereoQuadSpread);
	// synth.set(\out, sp);

	sub.set(\amp, 0.4 * vol * amp);
	sub.set(\freq, subFreq);
	sub.set(\moveRate, subRate);
	sub.set(\move, subDepth);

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
	// [m.gyroYFiltered.lincurve(-1.0, 1.0, 0.05, 2.0, 0) * 0.5, m.accelMassFiltered.linlin(0, 1.25, 0, 1)];//sub speed, sub depth
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z];
};
