var m = ~model;
var buffers;
var synth;
var group;
var lastTime=0;
var index = 0;

m.accelMassFilteredAttack = 0.5;
m.accelMassFilteredDecay = 0.9;

SynthDef(\thunder4Sampler, {|bufnum=0, out, amp=0.5, rate=1, start=0, pos=0, stereoSpreadWidth=0.125,
    attack=0.01, decay=0.1, sustain=0.3, release=0.9, gate=1,cutoff=50, rq=0.99|

	var lr = rate * BufRateScale.kr(bufnum);
	var cd = BufDur.kr(bufnum);
    var env = EnvGen.kr(Env.adsr(attack, decay, sustain, release), gate, timeScale: cd * 1, doneAction: 2);
	var sig = PlayBuf.ar(2, bufnum, rate: lr, startPos: start * BufFrames.kr(bufnum), loop: 0);
    sig = LPF.ar(sig, cutoff, rq);
    Out.ar(out, PanAz.ar(4, sig * amp * env, pos + (stereoSpreadWidth * [-1, 1])).sum);
}).add;

//------------------------------------------------------------
// intial state
//------------------------------------------------------------
~init = ~init <> { |d|

	var folder  = PathName("~/Downloads/yourDNASamples/thunder");
	postf("loading samples : % \n", folder);

	group = Group.new;

	~vdef.(\rainLayers, { |ev, c|
		var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
		var levels = [
			m.accelMassFiltered.clip2(0.8 * sens).linlin(0, 0.8 * sens,0,1),
			m.accelMassFiltered.clip2(1.6 * sens).linlin(0.8 * sens, 1.6 * sens,0,1),
			m.accelMassFiltered.clip2(2.8 * sens).linlin(1.6 * sens, 2.8 * sens,0,1),
			m.accelMassFiltered.clip2(6.0 * sens).linlin(2.8 * sens, 6.0 * sens,0,1)];
		var n = ev[\numPoints] ? 48;
		var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
		levels.do({ |lv, i|
			var r = c[\size] * (i + 1);
			if((lv * vol) > -80.dbamp, { c[\render].(Array.fill(n, { |j| c[\pos] + Polar(r * (1 + (lv * 0.3.rand2)), j / n * 2pi).asPoint }), 1, lv.max(0.05)) });
		});
		nil
	});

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
	var tail = ((dyingBuffers ? []).collect({ |b| if(b.numFrames.notNil, { b.duration }, 0) }).maxItem ? 0) * 0.9 + 0.5;
	group = nil;
	buffers = nil;
	synth = nil;

	fork {
		tail.wait;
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
	};

};

//------------------------------------------------------------
~next = {|d|

	var sens = d.params.sensitivity.lincurve(0.0, 1.0, 0.9, 0.1, 0);
	var vol = d.params.volume.lincurve(0.0, 1.0, 0.0, 1.0, 1);
	var move = m.accelMassFiltered.linlin(0, 2.5 * sens,0,1);
	var amp = m.accelMassFiltered.lincurve(0, 2.5 * sens,0.05,0.9,-2);
	var cutoff = m.accelMassFiltered.lincurve(0, 2.5 * sens, 50, 15000,-2);

	if((move > 0.1) and: { buffers.notNil }, {
		if(TempoClock.beats > (lastTime + 0.25),{
			var x = rrand(-0.8, 0.8);
			var pos = 2.0.rand;
			var stereoSpreadWidth = 0.125;
			lastTime = TempoClock.beats;
			synth = Synth(\thunder4Sampler, [
				\rate, [0.7,0.8,0.9,1.0,1.1,1.2,1.3].choose,//rrand(0.8, 1.3),
				\gate, 1,
				\amp, amp * vol,
        		\bufnum, buffers[index],
				\start, rrand(0.0, 0.15),
				\cutoff, cutoff,
				\pos, pos,
				\stereoSpreadWidth, stereoSpreadWidth
			], group);
			synth.server.sendBundle(0.3,[\n_set, synth.nodeID, \gate, 0]);
			(type: \customVisualEvent, amp: 0, dur: 0.01, viewID: d.port, shape: \rainLayers, numPoints: 12, sx: x, ex: x, startSize: 800, endSize: 800, startWidth: 3.5, endWidth: 1.5, startColor: Color.white.alpha_(0.7), endColor: Color.white.alpha_(0), duration: 0.5).play;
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