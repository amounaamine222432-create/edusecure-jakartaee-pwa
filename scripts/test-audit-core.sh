#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
find backend/edusecure-security/src/main backend/edusecure-persistence/src/main -name '*.java' > "$work/sources"
printf '%s\n' backend/edusecure-common/src/main/java/tn/supcom/edusecure/common/DocumentValidator.java backend/edusecure-api/src/main/java/tn/supcom/edusecure/api/DocumentService.java >> "$work/sources"
javac -d "$work" @"$work/sources"
cat > "$work/Smoke.java" <<'JAVA'
import tn.supcom.edusecure.audit.*;
import tn.supcom.edusecure.persistence.*;
import tn.supcom.edusecure.api.DocumentService;
import java.util.*;
import java.nio.file.*;
import java.util.stream.IntStream;
import static tn.supcom.edusecure.audit.AuditChain.*;
class Smoke {
  static void check(boolean ok) { if(!ok) throw new AssertionError(); }
  public static void main(String[] args) throws Exception {
    var chain=new AuditChain(new byte[32]); var store=new MemoryAuditStore(chain);
    var a=store.append("user\r\nsecret",Action.LOGIN,null,Outcome.FAILURE);
    var b=store.append("user",Action.LOGOUT,null,Outcome.SUCCESS);
    var anchor=AuditChain.head(store.events()); var genesis=new Anchor(0,GENESIS);
    check(chain.verify(store.events(),anchor)); check(!chain.verify(List.of(a),anchor));
    check(!chain.verify(List.of(b,a),genesis));
    var changed=new Event(a.sequence(),a.time(),a.actor(),a.action(),a.resource(),Outcome.SUCCESS,a.previous(),a.hash());
    check(!chain.verify(List.of(changed,b),anchor));
    byte[] other=new byte[32]; other[0]=1; check(!new AuditChain(other).verify(store.events(),anchor));
    check(!a.toString().contains("secret")); check(LogSanitizer.identifier("a\r\nb").equals("a__b"));
    try { store.events().clear(); throw new AssertionError(); } catch(UnsupportedOperationException expected) {}
    IntStream.range(0,100).parallel().forEach(i->store.append("user",Action.LOGIN,null,Outcome.SUCCESS));
    check(store.events().size()==102 && chain.verify(store.events(),anchor));
    var path=Path.of(args[0],"checkpoint"); AuditCheckpoint.advance(chain,store.events(),anchor,path);
    check(AuditCheckpoint.read(path).equals(AuditChain.head(store.events())));
    try { AuditCheckpoint.advance(chain,store.events(),anchor,path); throw new AssertionError(); } catch(FileAlreadyExistsException expected) {}
    var service=new DocumentService(); var issued=service.issue("test.pdf",new byte[]{1});
    check(service.verify(issued.id(),new byte[]{1})==DocumentService.VerificationStatus.VALID);
    check(service.verify(issued.id(),new byte[]{2})==DocumentService.VerificationStatus.INVALID);
    System.out.println("PASS: 13 core smoke checks");
  }
}
JAVA
javac -cp "$work" -d "$work" "$work/Smoke.java"
java -cp "$work" Smoke "$work"
