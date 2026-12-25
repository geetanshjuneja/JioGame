export const game = {
  id: 'quick-trivia',
  title: 'Quick Trivia',
  description: 'A quick game.',
  questionCount: 2,
  maxScore: 20,
  answeredCount: 0,
  inProgress: false,
};

export const question = {
  id: 'mars',
  prompt: 'Which planet is known as the Red Planet?',
  options: ['Venus', 'Mars'],
};

export const nextQuestion = {
  id: 'ocean',
  prompt: 'Which ocean is the largest?',
  options: ['Pacific', 'Atlantic'],
};

export const scoredAnswer = { questionId: 'mars', selectedOption: 1, points: 10 };

export const attempt = {
  id: 'abc-123',
  gameId: game.id,
  title: game.title,
  questionCount: game.questionCount,
  maxScore: game.maxScore,
  totalScore: 0,
  answers: [],
  nextQuestion: question,
  completed: false,
};
