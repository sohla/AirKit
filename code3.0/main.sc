(

var staker;
var machine = Require("machine.scd");
// Resolved here, where nowExecutingPath is this file, rather than inside
// waitForBoot - the tool is loaded after the server is up, and a relative
// Require from a deferred function has no file to be relative to.
var drumInputPath = thisProcess.nowExecutingPath.dirname.dirname +/+ "utils/drumInput.scd";
var personalityController = Require("personalityController.scd");
var oscController = Require("oscController.scd");
var visualCore = Require("visualCore.scd");
var screens = Require("screens.scd");
var hdmiRect;
var specsView;

var midiCC;
var midiNote;

// MIDI note numbers. Prev / next / mute : one per stick ID 1-8, nil = unused.
var midiPrev = [40,41,42,43,72,73,74,75];
var midiNext = [36,37,38,39,68,69,70,71];
var midiMute = [44,45,46,47,76,77,78,79];
// scaleIdx 0-4, shared by every personality (m.com.scaleIdx).
var midiScale = [48,49,50,51,80];

// Launchpad Mini MK3 pad colours. Painted when a stick comes online, and
// again only when its mute or the scale changes - prev / next send nothing.
var lpOut;
var lpPad;
var lpColour;
var lpPaintStick;
var lpPaintScale;
var labels;
var z;

// The one surface lives in ONE of these two hosts at a time - never both.
var visualHost;		// the visual tab page
var hdmiHost;		// inside the second-screen window
var setVisualTarget;
var ensureHdmi;

// Whichever host is not holding the surface gets this instead. A
// StaticText has no draw loop, so the idle side costs nothing.
var placeholder = { |host, text|
	host.removeAll;
	host.layout_(VLayout(
		StaticText()
			.string_(text)
			.align_(\center)
			.font_(Font(size: 20))
			.stringColor_(Color.gray(0.4))
	).margins_(0));
};

// The visual tab is built unconditionally, second screen or not. That is
// what lets the surface move at runtime : the tab set never changes shape,
// so plugging HDMI in re-parents the surface instead of rebuilding the UI.
var stack = {
	var deviceView = Require("deviceView.scd");
	var controlView = Require("controlView.scd");
	var systemView = Require("systemView.scd");
	var visualView = Require("visualView.scd");
	var visualTab = visualView.();
	var pages = [deviceView.()];

	labels = ["device"];

	visualHost = visualTab[\host];
	pages = pages.add(visualTab[\tab]);
	labels = labels.add("visual");

	pages = pages ++ [controlView.()];
	labels = labels ++ ["control"];

	pages = pages ++ [systemView.()];
	labels = labels ++ ["system"];

	View().layout_(staker = StackLayout(*pages));
};

var tabButton = {|i|
	UserView()
	.background_( if(i==0,Color.black.lighten(0.25),Color.black))
	.mouseDownAction_({|but|
		but.parent.children.do({|ab,i|
			if(but != ab, {
				ab.backColor_(Color.black);
			},{
				ab.backColor_(Color.black.lighten(0.25));
				staker.index = i;
			});
		},{});
	})
	.drawFunc_({|v|Pen.stringAtPoint(labels[i], (v.bounds.width-45/2)-40@25, Font(size:30), Color.white.darken(0.75))})
	.animate_(false)
};

var stackView = stack.();

var tabs = {
	View().layout_(HLayout(*labels.size.collect(tabButton)).spacing_(2).margins_(0)).maxHeight_(100);
};

var mainView = VLayout(
		tabs.(),
		stackView
).spacing_(4).margins_(0);

var shutdown = {
	midiCC.free;
	midiNote.free;
	lpPad !? { (midiPrev ++ midiNext ++ midiMute ++ midiScale).do { |n| lpPad.(n, 0) } };
	s.quit({
		0.exit;
	});
};

var initGUI = {

	QtGUI.palette = QPalette.dark;

	w = Window("AirKit", border: machine[\border])
		.bounds_(Rect(0,0,1280,800))
		.layout_(mainView)
		.front
		.background_(Color.black.lighten(0.25));

	if(machine[\fullScreen], { w.fullScreen });

	w.onClose = {
		shutdown.();
	};

	// Boot always puts the visuals on the Pi's own panel (the visual tab),
	// even with HDMI attached. The HDMI button (/airkit/visualTarget hdmi)
	// is what probes and moves them to the second screen.
	setVisualTarget.(\tab);

	CmdPeriod.doOnce({
		w.close;
		if(z.notNil, { z.close });
	});
};



// var input = ServerOptions.devices.indexOfEqual("USB Audio Device");
// var output = ServerOptions.devices.indexOfEqual("External Headphones");

// o = Server.local.options;
// o.inDevice = ServerOptions.devices[input];
// o.outDevice = ServerOptions.devices[output];
// o.numOutputBusChannels = 4;
// o.numInputBusChannels = 2;


"SC_JACK_DEFAULT_INPUTS".setenv("system");
"SC_JACK_DEFAULT_OUTPUTS".setenv("system");

s.volume = -2; // db
s.options.blockSize = machine[\blockSize];
machine[\hardwareBufferSize] !? { |v| s.options.hardwareBufferSize = v };
s.options.numBuffers = 2048;
s.options.memSize = 65536;   
s.options.numOutputBusChannels = machine[\numOutputs];
s.options.numInputBusChannels = machine[\numInputs];
s.latency = machine[\latency]; 



MIDIIn.connectAll;

s.waitForBoot({

	midiCC = MIDIFunc.cc({|...args|
		// args[1].postln;
		NetAddr.new("127.0.0.1", 57120).sendMsg(format("/airkit/cc/%",args[1]), args[0]);
	});

	// Sends the same OSC as the prev / next / title buttons, so every view follows.
	midiNote = MIDIFunc.noteOn({ |vel, num|
		var here = NetAddr.new("127.0.0.1", 57120);
		var stickFor = { |i| topEnvironment[\devices].detect({ |d| d.index == (i + 1) }) };
		if(vel > 0, {
			midiScale.indexOf(num) !? { |i| here.sendMsg("/airkit/scaleIdx", i) };
			midiPrev.indexOf(num) !? { |i| stickFor.(i) !? { |d| d.personality = d.personality - 1; here.sendMsg("/airkit/loadPersonality", d.port, d.personality) } };
			midiNext.indexOf(num) !? { |i| stickFor.(i) !? { |d| d.personality = d.personality + 1; here.sendMsg("/airkit/loadPersonality", d.port, d.personality) } };
			midiMute.indexOf(num) !? { |i| stickFor.(i) !? { |d| here.sendMsg(if(d.enabled, "/airkit/mute", "/airkit/unmute"), d.port) } };
		});
	});

	// velocity = palette colour; MIDI channel 1 static, 3 pulsing. Dim = bright + 2.
	lpColour = { |col, dim = false|
		var hsv = col.asHSV;
		var hues = [[0, 5], [0.08, 9], [0.16, 13], [0.33, 21], [0.5, 37], [0.66, 45], [0.83, 53], [1, 5]];
		var idx = if(hsv[1] < 0.2, 3, { hues.minItem({ |p| (p[0] - hsv[0]).abs })[1] });
		if(dim, idx + 2, idx)
	};
	lpPad = { |note, vel, chan = 0| note !? { lpOut !? { |o| o.noteOn(chan, note, vel) } } };
	lpPaintStick = { |d, muted|
		var i = d.index - 1;
		var c = lpColour.(d.color);
		lpPad.(midiPrev[i], c);
		lpPad.(midiNext[i], c);
		if(muted, { lpPad.(midiMute[i], 5, 2) }, { lpPad.(midiMute[i], c) });
	};
	lpPaintScale = { |sel| midiScale.do { |n, i| lpPad.(n, if(i == sel, 3, 1)) } };

	lpOut = MIDIOut.newByName("Launchpad Mini MK3", "LPMiniMK3 MIDI In", false);
	lpOut !? { |o| o.latency = 0 };
	(midiPrev ++ midiNext ++ midiMute).do { |n| lpPad.(n, 0) };
	lpPaintScale.(nil);

	OSCdef(\lpAddDevice, { |msg| topEnvironment[\devices].at(msg[1].asInteger) !? { |d| lpPaintStick.(d, d.enabled.not) } }, '/airkit/addDevice');
	OSCdef(\lpMute, { |msg| topEnvironment[\devices].at(msg[1].asInteger) !? { |d| lpPaintStick.(d, true) } }, '/airkit/mute');
	OSCdef(\lpUnmute, { |msg| topEnvironment[\devices].at(msg[1].asInteger) !? { |d| lpPaintStick.(d, false) } }, '/airkit/unmute');
	OSCdef(\lpScale, { |msg| lpPaintScale.(msg[1].asInteger.clip(0, 4)) }, '/airkit/scaleIdx');

	visualCore.latency = s.latency;

	["local port:", NetAddr.localAddr.port].postln;
	NetAddr.new("127.0.0.1", 57120).sendMsg("/airkit/startOSCListening", 57120);

	// Which screen the surface is on. Asking for \hdmi RE-PROBES first, so
	// a cable plugged in after boot is picked up here - the button press is
	// the detection. If there is still no second screen the request resolves
	// back to \tab, which is what makes the button "do nothing" without the
	// button itself knowing anything about screens.
	//
	// The resulting target is echoed on /airkit/visualTargetIs so the button
	// snaps back to whatever actually happened.
	setVisualTarget = { |name|
		var target = name.asSymbol;

		if((target == \hdmi) and: { ensureHdmi.().not }, { target = \tab });

		if(target == \hdmi, {
			visualCore.moveSurface(hdmiHost);
			placeholder.(visualHost, "visuals on HDMI");
		},{
			visualCore.moveSurface(visualHost);
			if(hdmiHost.notNil, { placeholder.(hdmiHost, "") });
		});

		NetAddr.new("127.0.0.1", 57120).sendMsg("/airkit/visualTargetIs", target.asString);
		target
	};

	// Re-probe the screens and make the second-screen window match what is
	// actually out there. Returns true if there is somewhere to put the
	// surface. Builds the window on first connect and reuses it after, so
	// replugging does not leak a Window per cable event.
	//
	// This is the ONLY place screens are detected after boot. Pressing the
	// HDMI button is the re-detect - deliberately, rather than a timer: the
	// probe shells out to xrandr, and unixCmdGetStdOut blocks the same
	// language thread that runs ~next at 33Hz.
	ensureHdmi = {
		var rect = screens.(machine[\screenProbe]);
		var moved = rect != hdmiRect;
		hdmiRect = rect;
		if(rect.notNil, {
			if(z.isNil, {
				hdmiHost = View().background_(Color.black);
				z = Window("AirKit Visuals", border: false)
					.layout_(VLayout(hdmiHost).margins_(0).spacing_(0))
					.background_(Color.black);
				z.userCanClose = false;
			});
			// setTopLeftBounds bypasses Window.flipY (which measures against
			// the PRIMARY screen height and would put it in the wrong place).
			//
			// macOS : fullscreen on that display hides its menu bar. Only
			// re-placed when the screen changed, so a repeat press does not
			// drop out of fullscreen and back.
			if(machine[\screenProbe] == \osx, {
				if(moved, {
					z.endFullScreen;
					z.setTopLeftBounds(rect, 0);
					z.fullScreen;
				});
			},{
				z.setTopLeftBounds(rect, 0);
			});
			z.front;
			if(w.notNil, { w.front });	// keep the panel focused on the DSI
		},{
			// the cable went away : drop a stale window rather than leave
			// the surface stranded on a screen that is no longer there.
			if(z.notNil, { z.close; z = nil });
			hdmiHost = nil;
		});
		hdmiHost.notNil
	};

	initGUI.();

	// Opens its own window and puts a group ahead of the default group, so
	// the SoundIn-triggered personalities hear it. Needs the server up, so it
	// loads here rather than with the Requires at the top.
	if(machine[\drumInput], { Require(drumInputPath) });

	// OSCdef, not OSCFunc : re-running main.sc replaces this rather than
	// stacking a second responder on the same address.
	OSCdef(\airkitVisualTarget, { |msg|
		{ setVisualTarget.(msg[1]) }.defer;
	}, '/airkit/visualTarget');

	ShutDown.add({"shut down...".postln});

});


)


