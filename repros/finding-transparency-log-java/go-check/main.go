package main

import (
	"bytes"
	"encoding/base64"
	"encoding/binary"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"

	"golang.org/x/mod/sumdb/note"
	"golang.org/x/mod/sumdb/tlog"
)

func tilePath(kind string, n int64, w int) string {
	last := fmt.Sprintf("%03d", n%1000)
	rest := n / 1000
	p := ""
	for rest > 0 {
		p = fmt.Sprintf("x%03d/", rest%1000) + p
		rest /= 1000
	}
	p = "tile/" + kind + "/" + p + last
	if w < 256 {
		p += ".p/" + strconv.Itoa(w)
	}
	return p
}

func must(err error) {
	if err != nil {
		fmt.Println("FAIL:", err)
		os.Exit(1)
	}
}

func main() {
	dir := os.Args[1]
	vkey, err := os.ReadFile(filepath.Join(dir, "vkey"))
	must(err)
	verifier, err := note.NewVerifier(strings.TrimSpace(string(vkey)))
	must(err)
	raw, err := os.ReadFile(filepath.Join(dir, "checkpoint"))
	must(err)
	n, err := note.Open(raw, note.VerifierList(verifier))
	must(err)
	lines := strings.Split(n.Text, "\n")
	size, err := strconv.ParseInt(lines[1], 10, 64)
	must(err)
	fmt.Printf("Go note.Open: signature by %s valid, size %d\n", n.Sigs[0].Name, size)

	var hashes []tlog.Hash
	reader := tlog.HashReaderFunc(func(idx []int64) ([]tlog.Hash, error) {
		out := make([]tlog.Hash, len(idx))
		for i, x := range idx {
			out[i] = hashes[x]
		}
		return out, nil
	})
	var count int64
	for b := int64(0); b*256 < size; b++ {
		w := 256
		if size-b*256 < 256 {
			w = int(size - b*256)
		}
		data, err := os.ReadFile(filepath.Join(dir, tilePath("entries", b, w)))
		must(err)
		for len(data) > 0 {
			l := int(binary.BigEndian.Uint16(data))
			entry := data[2 : 2+l]
			data = data[2+l:]
			hs, err := tlog.StoredHashes(count, entry, reader)
			must(err)
			hashes = append(hashes, hs...)
			count++
		}
	}
	root, err := tlog.TreeHash(size, reader)
	must(err)
	got := base64.StdEncoding.EncodeToString(root[:])
	if count != size || got != lines[2] {
		fmt.Printf("FAIL: Go computed %d entries, root %s, checkpoint says %s\n", count, got, lines[2])
		os.Exit(1)
	}
	fmt.Printf("Go tlog.TreeHash: root of %d entries equals the checkpoint root\n", size)

	tiles := 0
	for _, t := range tlog.NewTiles(8, 0, size) {
		want, err := tlog.ReadTileData(t, reader)
		must(err)
		have, err := os.ReadFile(filepath.Join(dir, tilePath(strconv.Itoa(t.L), t.N, t.W)))
		must(err)
		if !bytes.Equal(want, have) {
			fmt.Printf("FAIL: tile level %d index %d width %d differs\n", t.L, t.N, t.W)
			os.Exit(1)
		}
		tiles++
	}
	fmt.Printf("Go tlog.ReadTileData: all %d hash tiles written by Java are byte-identical\n", tiles)
}
