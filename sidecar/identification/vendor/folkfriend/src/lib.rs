// Modified for Tune Lad (2026): the WebAssembly wrapper, the CLI and the browser glue were removed, and
// `take_clean_features` / `enable_clean_features` added to FolkFriend so that the native service can read
// the cleaned energies the wasm wrapper exposed. The engine itself is unchanged.
pub mod abc;
pub mod decode;
pub mod feature;
pub mod ff_config;
pub mod index;
pub mod query;


pub struct FolkFriend {
    query_engine: query::QueryEngine,
    feature_extractor: feature::FeatureExtractor,
    feature_decoder: decode::FeatureDecoder,
    pitch_class_mode: bool,
}

impl FolkFriend {
    pub fn new() -> FolkFriend {
        FolkFriend {
            query_engine: query::QueryEngine::new(),
            feature_extractor: feature::FeatureExtractor::new(ff_config::SAMPLE_RATE_DEFAULT)
                .unwrap(),
            feature_decoder: decode::FeatureDecoder::new(ff_config::SAMPLE_RATE_DEFAULT).unwrap(),
            pitch_class_mode: false,
        }
    }

    pub fn version(&self) -> String {
        ff_config::VERSION.to_string()
    }

    pub fn load_index_from_json_string(&mut self, json_string: String) {
        let tune_index = index::tune_index_from_string(&json_string);
        self.query_engine.use_tune_index(tune_index);
    }

    pub fn set_sample_rate(
        &mut self,
        sample_rate: u32,
    ) -> Result<(), feature::signal::SampleRateError> {
        if self.feature_extractor.sample_rate != sample_rate {
            self.feature_extractor = feature::FeatureExtractor::new(sample_rate)?;
            self.feature_extractor.pitch_class_mode = self.pitch_class_mode;
        }
        if self.feature_decoder.sample_rate != sample_rate {
            self.feature_decoder = decode::FeatureDecoder::new(sample_rate)?;
        }
        Ok(())
    }

    pub fn feed_entire_pcm_signal(&mut self, pcm_signal: Vec<f32>) {
        self.feature_extractor.feed_signal(pcm_signal);
    }

    pub fn feed_single_pcm_window(&mut self, pcm_window: [f32; ff_config::SPEC_WINDOW_SIZE]) {
        self.feature_extractor.feed_window(pcm_window);
    }

    pub fn flush_pcm_buffer(&mut self) {
        self.feature_extractor.flush();
    }

    /// Switches this instance to pitch-class recognition (feature/pitch_class.rs):
    /// transcriptions become pitch-class contours and the index is folded to
    /// match, now or when loaded. One-way, per instance: an instance that also
    /// serves take_features (score following, tempo) must stay in the default mode.
    pub fn set_pitch_class_mode(&mut self) {
        self.pitch_class_mode = true;
        self.feature_extractor.pitch_class_mode = true;
        self.feature_extractor.flush();
        self.query_engine.use_pitch_classes();
    }

    /// Pitch-class mode (Cadence, 2026-11-07): "any pitch" — each window's tuning estimated and
    /// corrected (a session tuned up to a quarter-tone off A = 440 lands on the notes again) and
    /// the tune looked for in all twelve keys (one played in another key than the index's).
    /// Measured: off the written pitch (a quarter-tone up) 91/96 tunes instead of 8/96; at the
    /// written pitch the same tunes and false positives, with a few more wrong names shown for
    /// a moment; about 1.5x the time of a window. Off by default.
    pub fn set_any_pitch(&mut self, on: bool) {
        self.feature_extractor.pitch_class_tuning = on;
        self.query_engine.set_any_key(on);
    }

    /// Transcription (Cadence, 2026-11-23): the frames kept as magnitudes since the last flush
    /// (keep_magnitudes), decoded as pitch classes, each note with its octaves' energies —
    /// FeatureDecoder::decode_class_notes. Flushes.
    pub fn transcribe_notes(&mut self) -> Result<Vec<f32>, decode::DecoderError> {
        let fe = &self.feature_extractor;
        let frames = feature::pitch_class::transcription_frames(&fe.magnitudes, &fe.fft, &fe.interp_inds);
        self.feature_extractor.flush();
        let mut classes = feature::pitch_class::class_features(&frames);
        let fixed: Vec<feature::types::Frame> = frames
            .iter()
            .map(|f| {
                let mut g = *f;
                feature::pitch_class::fix_octaves(&mut g);
                g
            })
            .collect();
        self.feature_decoder.decode_class_notes(&mut classes, &fixed)
    }

    fn transcribe_pitch_classes(
        &mut self,
    ) -> Result<(decode::types::ContourString, decode::ContourDebugFeatures), decode::DecoderError> {
        let (mut features, tuning) = self.feature_extractor.pitch_class_features();
        self.feature_extractor.flush();
        self.feature_decoder
            .decode_pitch_class_contour(&mut features)
            .map(|(contour, mut debug)| {
                debug.tuning = tuning;
                (contour, debug)
            })
    }

    pub fn transcribe_pcm_buffer(
        &mut self,
    ) -> Result<decode::types::ContourString, decode::DecoderError> {
        if self.pitch_class_mode {
            return self.transcribe_pitch_classes().map(|(contour, _)| contour);
        }
        let lattice_path = self
            .feature_decoder
            .decode_lattice_path(&mut self.feature_extractor.features)?;
        let contour = self
            .feature_decoder
            .decode_contour(&lattice_path, &self.feature_extractor.features);
        self.feature_extractor.flush();
        return contour;
    }

    // Debug/experimental instrumentation (2026-08-18) — never called from the
    // production `transcribe_pcm_buffer` path, purely additive. See
    // `FolkFriendWASM::transcribe_pcm_buffer_debug`.
    pub fn transcribe_pcm_buffer_debug(
        &mut self,
    ) -> Result<(decode::types::ContourString, decode::ContourDebugFeatures), decode::DecoderError>
    {
        if self.pitch_class_mode {
            return self.transcribe_pitch_classes();
        }
        let lattice_path = self
            .feature_decoder
            .decode_lattice_path(&mut self.feature_extractor.features)?;
        let result = self
            .feature_decoder
            .decode_contour_debug(&lattice_path, &self.feature_extractor.features);
        self.feature_extractor.flush();
        return result;
    }

    pub fn run_transcription_query(
        &self,
        contour: &decode::types::ContourString,
    ) -> Result<query::TranscriptionQueryResults, query::QueryError> {
        self.query_engine.run_contour_query(contour)
    }

    pub fn run_name_query(
        &self,
        query: &String,
    ) -> Result<query::NameQueryResults, query::QueryError> {
        self.query_engine.run_name_query(query)
    }

    pub fn contour_to_abc(&self, contour_string: &decode::types::ContourString) -> String {
        let contour: decode::types::Contour =
            decode::types::contour_string_to_contour(contour_string);
        return abc::contour_to_abc(&contour);
    }

    pub fn settings_from_tune_id(
        &self,
        tune_id: index::schema::TuneID,
    ) -> Result<Vec<(index::schema::SettingID, index::schema::Setting)>, query::QueryError> {
        self.query_engine.settings_from_tune_id(tune_id)
    }

    pub fn aliases_from_tune_id(
        &self,
        tune_id: index::schema::TuneID,
    ) -> Result<Vec<String>, query::QueryError> {
        self.query_engine.aliases_from_tune_id(tune_id)
    }

    /// Score following (Cadence, 2026-11-07, feature/clean.rs): from now on this instance
    /// streams the frames it is fed into cleaned 48-note energies.
    pub fn enable_clean_features(&mut self) {
        self.feature_extractor.flush();
        self.feature_extractor.clean_mode = true;
    }

    /// The cleaned frames fed since the last call (frames x 48, flattened): each note minus its
    /// median over `drone_frames` frames, the median taken every `stride` frames, then the
    /// `top_k` strongest notes of each frame kept (0 = all). Flushes.
    pub fn take_clean_features(&mut self, drone_frames: usize, causal: bool, stride: usize, top_k: usize) -> Vec<f32> {
        let fe = &mut self.feature_extractor;
        let mut frames = fe.clean.finish(&fe.fft, &fe.interp_inds);
        feature::clean::remove_drone_sliding(&mut frames, drone_frames, causal, stride);
        for f in frames.iter_mut() {
            feature::clean::keep_strongest(f, top_k);
        }
        frames.iter().flat_map(|f| f.iter().copied()).collect()
    }

    pub fn set_num_repass(&mut self, num_repass: usize) {
        self.query_engine.set_num_repass(num_repass);
    }

    pub fn set_min_query_length(&mut self, min_query_length: usize) {
        self.query_engine.set_min_query_length(min_query_length);
    }

    pub fn set_source_order(&mut self, order: Vec<String>) {
        self.query_engine.set_source_order(order);
    }

    pub fn load_index(&mut self, tune_index: index::TuneIndex) {
        self.query_engine.use_tune_index(tune_index);
    }

    /// The loaded index, when there is one.
    pub fn tune_index(&self) -> Option<&index::TuneIndex> {
        self.query_engine.tune_index.as_ref()
    }
}
