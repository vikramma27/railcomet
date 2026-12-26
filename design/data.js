// Sample data for the design. Station positions are approximate; train times are placeholders, not a timetable.
const P = {
  MS: ['Chennai Egmore', 13.08, 80.26], MAS: ['Chennai Central', 13.083, 80.275], TBM: ['Tambaram', 12.925, 80.118], CGL: ['Chengalpattu', 12.693, 79.981], TMV: ['Tindivanam', 12.24, 79.65], VM: ['Villupuram', 11.942, 79.499], VRI: ['Vriddhachalam', 11.54, 79.33], ALU: ['Ariyalur', 11.14, 79.08], TPJ: ['Trichy', 10.794, 78.685], MPA: ['Manaparai', 10.607, 78.425], DG: ['Dindigul', 10.36, 77.98], SDN: ['Sholavandan', 10.02, 77.96], MDU: ['Madurai', 9.92, 78.11],
  AJJ: ['Arakkonam', 13.08, 79.67], KPD: ['Katpadi', 12.97, 79.14], JTJ: ['Jolarpettai', 12.57, 78.58], KPN: ['Kuppam', 12.75, 78.34], SBC: ['Bengaluru', 12.98, 77.6], SA: ['Salem', 11.67, 78.11], ED: ['Erode', 11.33, 77.72], TUP: ['Tiruppur', 11.11, 77.34], CBE: ['Coimbatore', 11.0, 76.97], PGT: ['Palakkad', 10.78, 76.65], KRR: ['Karur', 10.96, 78.08], POY: ['Pollachi', 10.66, 77.0], PLNI: ['Palani', 10.45, 77.52],
  CUPJ: ['Cuddalore', 11.72, 79.77], MV: ['Mayiladuthurai', 11.1, 79.65], KMU: ['Kumbakonam', 10.96, 79.38], TJ: ['Thanjavur', 10.78, 79.13], NGT: ['Nagapattinam', 10.765, 79.84], PDKT: ['Pudukkottai', 10.38, 78.82], KKDI: ['Karaikudi', 10.07, 78.78], MNM: ['Manamadurai', 9.7, 78.46], RMD: ['Ramanathapuram', 9.37, 78.83], RMM: ['Rameswaram', 9.28, 79.31], VPT: ['Virudhunagar', 9.585, 77.957], CVP: ['Kovilpatti', 9.17, 77.87], TEN: ['Tirunelveli', 8.73, 77.71], TN: ['Thoothukudi', 8.8, 78.14], NCJ: ['Nagercoil', 8.17, 77.44], CAPE: ['Kanyakumari', 8.09, 77.54], TSI: ['Tenkasi', 8.96, 77.31], TNM: ['Tiruvannamalai', 12.23, 79.07], VLR: ['Vellore', 12.92, 79.13],
  GDR: ['Gudur', 14.15, 79.85], NLR: ['Nellore', 14.44, 79.98], OGL: ['Ongole', 15.5, 80.05], BZA: ['Vijayawada', 16.52, 80.62], RU: ['Renigunta', 13.65, 79.51], MYS: ['Mysuru', 12.31, 76.65], TCR: ['Thrissur', 10.52, 76.21], ERS: ['Kochi', 9.97, 76.29], QLN: ['Kollam', 8.89, 76.6], TVC: ['Thiruvananthapuram', 8.49, 76.95], CLT: ['Kozhikode', 11.25, 75.78], MAQ: ['Mangaluru', 12.87, 74.85], PDY: ['Puducherry', 11.93, 79.82]
};
const NET = ['MS TBM CGL TMV VM VRI ALU TPJ MPA DG SDN MDU VPT CVP TEN NCJ CAPE', 'MS MAS AJJ KPD JTJ KPN SBC MYS', 'JTJ SA ED TUP CBE PGT TCR ERS QLN TVC NCJ', 'VM CUPJ MV KMU TJ TPJ', 'MV NGT TJ', 'TPJ PDKT KKDI MNM RMD RMM', 'MDU MNM', 'KKDI VPT', 'TPJ KRR ED', 'KRR SA', 'KRR DG', 'DG PLNI POY PGT', 'POY CBE', 'KPD VLR TNM VM', 'CGL AJJ RU GDR', 'MS GDR NLR OGL BZA', 'KPD RU', 'SA VRI', 'VPT TSI TEN', 'CVP TN', 'PGT CLT MAQ', 'TSI QLN', 'VM PDY'].map(s => s.split(' '));
const DOWN = 'MS TBM CGL TMV VM VRI ALU TPJ MPA DG SDN MDU'.split(' '), UPWARD = [...DOWN].reverse();
const st = s => s.split(' ').map(x => { const [c, t] = x.split('@'); const [h, m] = t.split(':'); return { c, m: h * 60 + +m }; }).map((x, i, a) => ({ ...x, m: x.m + (x.m < a[0].m ? 1440 : 0) }));
const TRAINS = [
  { id: 'vb', n: '20627', t: 'Vande Bharat', dir: 'down', path: DOWN, s: st('MS@05:00 TBM@05:23 VM@06:52 TPJ@08:55 DG@09:55 MDU@10:38'), pf: 4 },
  { id: 'tejas', n: '22671', t: 'Tejas Express', dir: 'down', path: DOWN, s: st('MS@06:00 TBM@06:27 VM@07:55 TPJ@10:20 DG@11:23 MDU@12:15'), pf: 1 },
  { id: 'guru', n: '16127', t: 'Guruvayur Express', dir: 'down', path: DOWN, s: st('MS@10:20 TBM@10:48 CGL@11:18 VM@12:50 VRI@13:33 ALU@14:08 TPJ@15:20 DG@16:45 MDU@17:50'), pf: 3 },
  { id: 'vaigai', n: '12635', t: 'Vaigai Express', dir: 'down', path: DOWN, s: st('MS@13:45 TBM@14:10 CGL@14:40 VM@16:00 VRI@16:42 ALU@17:17 TPJ@18:25 DG@19:50 MDU@21:15'), pf: 1 },
  { id: 'nellai', n: '12631', t: 'Nellai Express', dir: 'down', path: DOWN, s: st('MS@20:40 TBM@21:08 CGL@21:38 VM@23:00 VRI@23:43 TPJ@01:20 DG@02:45 MDU@03:50'), pf: 2 },
  { id: 'pandian', n: '12637', t: 'Pandian Express', dir: 'down', path: DOWN, s: st('MS@21:40 TBM@22:08 CGL@22:38 VM@00:05 VRI@00:45 ALU@01:20 TPJ@02:35 DG@04:05 MDU@05:25'), pf: 5 },
  { id: 'vaigai2', n: '12636', t: 'Vaigai Express', dir: 'up', path: UPWARD, s: st('MDU@06:45 DG@07:40 TPJ@09:05 ALU@09:57 VRI@10:35 VM@11:25 CGL@12:50 TBM@13:20 MS@14:00'), pf: 1 },
  { id: 'tejas2', n: '22672', t: 'Tejas Express', dir: 'up', path: UPWARD, s: st('MDU@15:00 DG@15:52 TPJ@16:50 VM@19:00 TBM@20:38 MS@21:15'), pf: 4 },
  { id: 'vb2', n: '20628', t: 'Vande Bharat', dir: 'up', path: UPWARD, s: st('MDU@18:30 DG@19:15 TPJ@20:15 VM@22:12 TBM@23:20 MS@23:45'), pf: 1 },
  { id: 'pandian2', n: '12638', t: 'Pandian Express', dir: 'up', path: UPWARD, s: st('MDU@21:35 DG@22:27 TPJ@23:50 VRI@01:45 VM@02:28 CGL@04:03 TBM@04:33 MS@05:20'), pf: 2 },
  { id: 'mail', n: '12657', t: 'Bengaluru Mail', dir: 'other', path: 'MAS AJJ KPD JTJ KPN SBC'.split(' '), s: st('MAS@23:00 AJJ@23:58 KPD@00:58 JTJ@02:15 SBC@05:00'), pf: 0 },
  { id: 'spl', n: 'Special', t: 'Tambaram to Trichy', dir: 'other', path: DOWN.slice(1, 8), s: [{ c: 'TBM' }, { c: 'TPJ' }], pf: 0 }
];
const byId = id => TRAINS.find(t => t.id === id), nm = c => P[c][0];
const hm = m => { m = ((Math.round(m) % 1440) + 1440) % 1440; return String(m / 60 | 0).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0'); };
