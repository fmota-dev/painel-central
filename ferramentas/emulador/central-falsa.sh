# Tela de toque USB falsa, no lugar da central: $1 segundos de vida; cada linha "x y" em dedos vira um toque.
# Multitoque de propósito: a de um dedo só o Android trata como mouse, e um defeito dele nesse caminho derruba o sistema.
D='5,13,9,4,161,1,9,34,161,2,9,66,21,0,37,1,117,1,149,1,129,2,149,7,129,3,37,127,117,8,149,1,9,81,129,2,5,1,38,0,4,117,16,9,48,129,2,9,49,129,2,192,5,13,37,127,117,8,149,1,9,84,129,2,192'
cd /data/local/tmp; : > dedos
( echo "{\"id\":1,\"command\":\"register\",\"name\":\"CentralFalsa\",\"vid\":6353,\"pid\":11521,\"bus\":\"usb\",\"descriptor\":[$D]}"
 f=$(( $(date +%s) + $1 )); n=0
 while [ $(date +%s) -lt $f ]; do t=$(wc -l < dedos); while [ $n -lt $t ]; do n=$((n+1)); set -- $(sed -n ${n}p dedos); rx=$(( 1024 - $2*1024/600 )); ry=$(( $1*1024/1000 ))
  for s in 1 0; do echo "{\"id\":1,\"command\":\"report\",\"report\":[$s,0,$((rx%256)),$((rx/256)),$((ry%256)),$((ry/256)),1]}"; sleep 0.1; done; done; sleep 0.2; done ) | hid - >/dev/null
