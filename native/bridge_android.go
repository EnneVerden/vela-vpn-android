package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"encoding/json"
	box "github.com/sagernet/sing-box"
	"sync"
	"unsafe"
)

var engineLock sync.Mutex
var running *box.Box

//export velaInspect
func velaInspect(data unsafe.Pointer, length C.int) *C.char {
	p, err := parseProfile(string(C.GoBytes(data, length)))
	if err != nil {
		b, _ := json.Marshal(obj{"error": err.Error()})
		return C.CString(string(b))
	}
	return C.CString(string(p.info()))
}

//export velaStart
func velaStart(fd C.int, data unsafe.Pointer, size C.int, ip *C.char, rules *C.char) C.int {
	engineLock.Lock()
	defer engineLock.Unlock()
	if running != nil {
		return 1
	}
	p, err := parseProfile(string(C.GoBytes(data, size)))
	if err != nil {
		return 2
	}
	var domains []domainRule
	if json.Unmarshal([]byte(C.GoString(rules)), &domains) != nil {
		return 3
	}
	conf, err := p.config(C.GoString(ip), domains)
	if err != nil {
		return 4
	}
	encoded, err := json.Marshal(conf)
	if err != nil {
		return 4
	}
	running, err = openEngine(engineContext(&phonePlatform{tunFD: int(fd)}), encoded)
	if err != nil {
		return 5
	}
	return 0
}

//export velaStop
func velaStop() {
	engineLock.Lock()
	defer engineLock.Unlock()
	if running != nil {
		running.Close()
		running = nil
	}
}
