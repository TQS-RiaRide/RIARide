import { useEffect, useId, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useReportProblem } from '../../backend/queries';
import Sheet from '../../components/ui/Sheet';
import { Button } from '../../components/ui/ui';
import { useErrorText } from '../../lib/errors';

interface ProblemSheetProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  tripId: string;
  onReported: () => void;
}

const MAX_DESCRIPTION = 500;

const PROBLEM_ERRORS = {
  '409:Problem already reported': 'guest:problem.alreadyReported',
  '409:Problem not reportable': 'guest:problem.notReportable',
};

// The guest tells the operator what is wrong with the bike of this trip, while riding or just
// after (RIA-133). The bike is the trip's: the guest never names another one.
export default function ProblemSheet({
  open,
  onOpenChange,
  tripId,
  onReported,
}: ProblemSheetProps) {
  const { t } = useTranslation('guest');
  const report = useReportProblem();
  const errorText = useErrorText();
  const [description, setDescription] = useState('');
  const fieldId = useId();

  useEffect(() => {
    if (open) report.reset();
    // reset only when the sheet opens
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const text = description.trim();
    if (!text) return;
    report.mutate(
      { tripId, description: text },
      {
        onSuccess: () => {
          setDescription('');
          onOpenChange(false);
          onReported();
        },
      },
    );
  };

  return (
    <Sheet
      open={open}
      onOpenChange={onOpenChange}
      title={t('problem.title')}
      description={t('problem.description')}
    >
      <form className="code-form" onSubmit={submit}>
        <div className="field">
          <label className="field-label" htmlFor={fieldId}>
            {t('problem.label')}
          </label>
          <textarea
            id={fieldId}
            className="input sq"
            rows={4}
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            placeholder={t('problem.placeholder')}
            maxLength={MAX_DESCRIPTION}
          />
        </div>
        {report.isError && (
          <p role="alert" className="field-error">
            {errorText(report.error, PROBLEM_ERRORS)}
          </p>
        )}
        <Button
          type="submit"
          variant="primary"
          size="lg"
          busy={report.isPending}
          disabled={report.isPending || !description.trim()}
        >
          {t('problem.submit')}
        </Button>
      </form>
    </Sheet>
  );
}
