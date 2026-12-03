var m = ~model;
var buffers;
var synth;
var group;
var lastTime=0;
var index = 0;
var verbBus;
var verb;

m.accelMassFilteredAttack = 0.99;
m.accelMassFilteredDecay = 0.99;

SynthDef(\thunder4Sampler, {|bufnum=0, out, amp=0.5, rate=1, start=0, pos=0, stereoSpreadWidth=0.125,
    attack=0.01, decay=0.1, sustain=0.3, release=0.9, gate=1,cutoff=50, rq=0.99, verbOut=0, send=0|

	var lr = rate * BufRateScale.kr(bufnum);
	var cd = BufDur.kr(bufnum);
    var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, timeScale: cd * 1, doneAction: 2);
	var sig = PlayBuf.ar(2, bufnum, rate: lr, startPos: start * BufFrames.kr(bufnum), loop: 0);
    sig = LPF.ar(sig, cutoff, rq) * amp * env;
    // Out.ar(out, PanAz.ar(4, sig * amp * env, pos + (stereoSpreadWidth * [-1, 1])).sum);
    Out.ar(out, PanAz.ar(4, sig, pos + (stereoSpreadWidth * [-1, 1])).sum);
    Out.ar(verbOut, sig * send);
}).add;

SynthDef(\thunder4Verb, {|in=0, out=0, freq=300, decay=4, amp=0.5, gate=1, release=4|
	var env = EnvGen.kr(Env.asr(0.01, 1, release), gate, doneAction: 2);
	var src = HPF.ar(In.ar(in, 2).sum, freq.lag(0.1));
	var wet = 4.collect({
		var x = Mix(CombL.ar(src, 0.1, { rrand(0.03, 0.09) } ! 4, decay.lag(0.5))) * 0.25;
		3.do({ x = AllpassN.ar(x, 0.05, rrand(0.005, 0.05), 1) });
		x
	});
	Out.ar(out, LeakDC.ar(wet) * amp * env);
}).add;

//------------------------------------------------------------
// intial state
//------------------------------------------------------------
~init = ~init <> { |d|

	var folder  = PathName("~/Downloads/yourDNASamples/thunder");
	postf("loading samples : % \n", folder);

	group = Group.new;
	verbBus = Bus.audio(s, 2);
	verb = Synth.tail(group, \thunder4Verb, [\in, verbBus, \out, 0]);

	buffers = folder.entries.collect({ |path,i|
		Buffer.read(s, path.fullPath, action:{|buf|
			postf("buffer alloc [%] \n", buf);
			if(folder.entries.size - 1 == i,{
				"samples loaded".postln;
			});
		});
	});

	m.com.bgColor = Color.black;
};

~deinit = ~deinit <> {

	// if(synth.notNil, {
	// 	synth.onFree({
	// 		"all synths on free".postln;
	// 		buffers.do({|buf|
	// 			{
	// 				postf("buffer dealloc [%] \n", buf);
	// 				buf.free;
	// 				s.sync;
	// 			}.fork;
	// 		});
	// 	});
	// 	synth.set(\gate, 0);	
	// });
	// synth.sendMsg(\gate, 0);
	var dying = group;
	var dyingBuffers = buffers;
	var dyingVerb = verb;
	var dyingVerbBus = verbBus;
	var tail = ((dyingBuffers ? []).collect({ |b| if(b.numFrames.notNil, { b.duration }, 0) }).maxItem ? 0) * 0.9 + 0.5;
	group = nil;
	buffers = nil;
	synth = nil;
	verb = nil;
	verbBus = nil;

	fork {
		tail.wait;
		dyingVerb !? { dyingVerb.set(\gate, 0) };
		4.5.wait;
		if(dying.notNil, {
			s.bind { dying.freeAll };
			s.sync;
			dying.free;
		});
		dyingBuffers.do({|buf|
			buf.free;
			s.sync;
			postf("buffer dealloc [%] \n", buf);
		});
		dyingVerbBus !? { dyingVerbBus.free };
	};

};

//------------------------------------------------------------
~next = {|d|

	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var move = m.accelMassFiltered.linlin(0, 10.5 * sens,0,1);
	var amp = m.accelMassFiltered.lincurve(0, 10.5 * sens,0.05,0.9,-2);
	var cutoff = m.accelMassFiltered.lincurve(0, 2.5 * sens, 500, 15000,-2);
	var verbFreq = 100;
	var verbDecay = 2;
	var verbSend = 0.3;

	verb !? { |x| x.set(\freq, verbFreq, \decay, verbDecay) };

	if((move > 0.1) and: { buffers.notNil }, {
		if(TempoClock.beats > (lastTime + 0.25),{
			var pos = [-0.25, 0.25, 0.75, 1.25].choose;
			var stereoSpreadWidth = 1;
			lastTime = TempoClock.beats;
			synth = Synth(\thunder4Sampler, [
				\rate, [0.7,0.8,0.9,1.0,1.1,1.2,1.3].choose,//rrand(0.8, 1.3),
				\gate, 1,
				\amp, amp * vol,
        		\bufnum, buffers[index],
				\start, rrand(0.0, 0.08),
				\cutoff, cutoff,
				\pos, rrand(-0.25,1.25),
				\stereoSpreadWidth, stereoSpreadWidth,
				\verbOut, verbBus,
				\send, verbSend
			], group);
			synth.server.sendBundle(0.3,[\n_set, synth.nodeID, \gate, 0]);
			index = index + 1;
      if(index >= buffers.size,{ index = 3});
		});
	});
};

//------------------------------------------------------------
~plotMin = -1;
~plotMax = 1;
~plot = { |d,p|
	[m.rrateMass * 0.1, m.rrateMassFiltered * 0.1];
	// [m.accelMass * 0.3, m.accelMassFiltered * 0.5];
	// [m.rrateMassFiltered, m.rrateMassThreshold];
	// [m.rrateMassFiltered, m.rrateMassThreshold, m.accelMassAmp];
	// [d.sensors.gyroEvent.x, d.sensors.gyroEvent.y, d.sensors.gyroEvent.z];
	// [d.sensors.rrateEvent.x, d.sensors.rrateEvent.y, d.sensors.rrateEvent.z];
	// [d.sensors.accelEvent.x, d.sensors.accelEvent.y, d.sensors.accelEvent.z];


};